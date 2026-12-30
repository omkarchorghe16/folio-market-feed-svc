package com.stocknews.mutualfund;

import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.Instalment;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.PlanType;
import com.stocknews.mutualfund.nav.NavHistory;
import com.stocknews.mutualfund.nav.NavHistory.NavPoint;
import com.stocknews.mutualfund.nav.NavHistoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MutualFundInstalmentServiceTest {
    private static final BigDecimal AMOUNT = new BigDecimal("1000");

    private final MfFundRepository funds = mock(MfFundRepository.class);
    private final MfFundPlanRepository plans = mock(MfFundPlanRepository.class);
    private final NavHistoryService histories = mock(NavHistoryService.class);
    private final MutualFundInstalmentService service = new MutualFundInstalmentService(funds, plans, histories);

    @BeforeEach
    void setUp() {
        MfFund fund = new MfFund();
        fund.setId(1);
        when(funds.findBySchemeCode("100001")).thenReturn(Optional.of(fund));
        when(histories.getHistory("100001")).thenReturn(new NavHistory(List.of(point("2026-01-30", "10"),
                point("2026-02-02", "20"), point("2026-02-27", "25"), point("2026-03-02", "40"),
                point("2026-03-31", "50"), point("2026-04-20", "80"))));
    }

    private static NavPoint point(String date, String nav) {
        return new NavPoint(LocalDate.parse(date), new BigDecimal(nav));
    }

    private List<Instalment> instalments(String start, String end) {
        return service.getInstalments("100001", PlanType.DIRECT, AMOUNT, LocalDate.parse(start), LocalDate.parse(end))
                .instalments();
    }

    @Test
    void buysEveryMonthAtTheNavOfTheDayOrTheNextWorkingDay() {
        assertThat(instalments("2026-01-31", "2026-04-15"))
                .extracting(Instalment::date, Instalment::navDate, instalment -> instalment.units().toPlainString())
                .containsExactly(
                        tuple(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 2), "50.0000"),
                        tuple(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 2), "25.0000"),
                        tuple(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 31), "20.0000"));
    }

    @Test
    void leavesOutMonthsBeforeTheLaunchAndAfterTheLastNav() {
        assertThat(instalments("2025-11-30", "2026-08-01")).extracting(Instalment::date)
                .containsExactly(LocalDate.of(2026, 1, 30), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 30));
        assertThat(instalments("2026-04-21", "2026-08-01")).isEmpty();
    }

    @Test
    void usesTheRegularPlansOwnNavs() {
        MfFundPlan dividend = plan("Dividend", "100002");
        MfFundPlan growth = plan("Growth", "100003");
        when(plans.findByFundIdOrderByPlanTypeAsc(1)).thenReturn(List.of(dividend, growth));
        when(histories.getHistory("100003")).thenReturn(new NavHistory(List.of(point("2026-01-05", "8"))));

        assertThat(service.getInstalments("100001", PlanType.REGULAR, AMOUNT, LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 5)).instalments()).extracting(Instalment::units)
                .containsExactly(new BigDecimal("125.0000"));
    }

    private static MfFundPlan plan(String schemeType, String code) {
        MfFundPlan plan = new MfFundPlan();
        plan.setPlanType("Regular");
        plan.setSchemeType(schemeType);
        plan.setSchemeCode(code);
        return plan;
    }

    @Test
    void saysWhatIsMissing() {
        when(histories.getHistory("100001")).thenThrow(new MutualFundSourceException("down", null));

        assertThatThrownBy(() -> instalments("2026-01-05", "2026-02-05"))
                .asInstanceOf(type(ResponseStatusException.class))
                .extracting(ResponseStatusException::getStatusCode).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThatThrownBy(() -> instalments("2026-02-05", "2026-01-05"))
                .asInstanceOf(type(ResponseStatusException.class))
                .extracting(ResponseStatusException::getStatusCode).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> service.getInstalments("100001", PlanType.REGULAR, AMOUNT, LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 5))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getInstalments("9", PlanType.DIRECT, AMOUNT, LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 5))).isInstanceOf(ResourceNotFoundException.class);
    }
}
