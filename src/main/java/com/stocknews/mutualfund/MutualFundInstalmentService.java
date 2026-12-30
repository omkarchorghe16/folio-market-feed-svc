package com.stocknews.mutualfund;

import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.Instalment;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.InstalmentsResponse;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.PlanType;
import com.stocknews.mutualfund.nav.NavHistory;
import com.stocknews.mutualfund.nav.NavHistory.NavPoint;
import com.stocknews.mutualfund.nav.NavHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Works out at which NAV each monthly instalment of a SIP was bought and how many units it gave. An estimate: stamp duty
 * (0.005%) and the days a payment took are not known here, so a statement can differ slightly.
 */
@Service
@RequiredArgsConstructor
public class MutualFundInstalmentService {
    private static final Pattern AMFI_CODE = Pattern.compile("[0-9]{1,10}");
    private static final int UNIT_DECIMALS = 4;
    /** Longer than any row of holidays. A day without a NAV for longer lies before the plan's launch. */
    private static final int MAX_DAYS_TO_NAV = 10;

    private final MfFundRepository fundRepository;
    private final MfFundPlanRepository planRepository;
    private final NavHistoryService navHistoryService;

    /** The instalments due from startDate to endDate, one each month on startDate's day (or the month's last). */
    public InstalmentsResponse getInstalments(String schemeCode, PlanType planType, BigDecimal amount,
            LocalDate startDate, LocalDate endDate) {
        if (endDate.isBefore(startDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The end date must not be before the start date");
        }
        NavHistory history = readHistory(planCode(schemeCode, planType));
        List<Instalment> instalments = new ArrayList<>();
        // Always counted from the start, so that the 31st stays the 31st after a shorter month.
        LocalDate due = startDate;
        for (int month = 1; !due.isAfter(endDate) && !due.isAfter(history.lastDate()); month++) {
            LocalDate date = due;
            history.onOrAfter(date)
                    .filter(point -> !point.date().isAfter(date.plusDays(MAX_DAYS_TO_NAV)))
                    .ifPresent(point -> instalments.add(toInstalment(date, point, amount)));
            due = startDate.plusMonths(month);
        }
        return new InstalmentsResponse(schemeCode, planType, history.lastDate(), List.copyOf(instalments));
    }

    private static Instalment toInstalment(LocalDate date, NavPoint point, BigDecimal amount) {
        return new Instalment(date, point.date(), point.nav(), amount,
                amount.divide(point.nav(), UNIT_DECIMALS, RoundingMode.HALF_UP));
    }

    private NavHistory readHistory(String planCode) {
        try {
            return navHistoryService.getHistory(planCode);
        } catch (MutualFundSourceException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Past NAVs of this fund are not available right now", exception);
        }
    }

    /** The AMFI code of the plan. The catalog's own code is the Direct plan's. */
    private String planCode(String schemeCode, PlanType planType) {
        MfFund fund = fundRepository.findBySchemeCode(schemeCode)
                .orElseThrow(() -> new ResourceNotFoundException("No mutual fund with scheme code " + schemeCode));
        String code = planType == PlanType.DIRECT ? schemeCode
                : planRepository.findByFundIdOrderByPlanTypeAsc(fund.getId()).stream()
                        .filter(plan -> "Regular".equalsIgnoreCase(plan.getPlanType())
                                && "Growth".equalsIgnoreCase(plan.getSchemeType()))
                        .map(MfFundPlan::getSchemeCode)
                        .findFirst()
                        .orElse("");
        if (code == null || !AMFI_CODE.matcher(code).matches()) {
            throw new ResourceNotFoundException("Past NAVs of this plan are not known");
        }
        return code;
    }
}
