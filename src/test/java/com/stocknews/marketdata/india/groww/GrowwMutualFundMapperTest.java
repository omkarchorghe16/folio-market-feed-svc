package com.stocknews.marketdata.india.groww;

import com.stocknews.mutualfund.MutualFundDetail;
import com.stocknews.mutualfund.MutualFundListPage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.stocknews.mutualfund.MutualFundListPage.Listing;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Maps real Groww answers (saved in src/test/resources/groww, trimmed) to the provider-neutral records. */
class GrowwMutualFundMapperTest {
    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

    private JsonNode fixture(String name) throws IOException {
        try (InputStream stream = new ClassPathResource("groww/" + name).getInputStream()) {
            return objectMapper.readTree(stream);
        }
    }

    @Test
    void mapsAListPage() throws IOException {
        MutualFundListPage page = GrowwMutualFundMapper.toListPage(fixture("scheme-list.json"));

        assertEquals(1725, page.totalResults());
        assertEquals(3, page.funds().size());
        Listing first = page.funds().get(0);
        assertEquals("148490", first.schemeCode());
        assertEquals("SBI", first.amcCode());
        assertEquals("SBI Mutual Fund", first.amcName());
        assertEquals("Hybrid", first.group());
        assertEquals("Aggressive Hybrid", first.category());
        assertEquals("Direct", first.planType());
        assertEquals(new BigDecimal("3589.1411"), first.aumCrore());
        assertEquals(6, first.riskRating());
        assertEquals(LocalDate.of(2025, 7, 3), first.launchDate());
        assertTrue(first.availableForInvestment());
    }

    @Test
    void mapsTheDirectPlanDetail() throws IOException {
        MutualFundDetail detail = GrowwMutualFundMapper.toDetail(fixture("scheme-detail-direct.json")).orElseThrow();

        assertEquals("122639", detail.schemeCode());
        assertEquals("122639", detail.directSchemeCode());
        assertEquals("parag-parikh-long-term-value-fund-regular-growth", detail.regularSlug());
        assertEquals("PPFAS", detail.amc().code());
        assertEquals("PPFAS Mutual Fund", detail.amc().name());
        assertEquals(23, detail.amc().rank());
        assertEquals(LocalDate.of(2012, 10, 10), detail.amc().launchDate());
        assertEquals("Equity", detail.category().group());
        assertEquals("Flexi Cap", detail.category().name());
        assertEquals(LocalDate.of(2026, 12, 11), detail.navDate());
        assertEquals(new BigDecimal("0.68"), detail.expenseRatio());
        assertEquals("Very High", detail.risk());
        assertEquals(LocalDate.of(2013, 5, 24), detail.launchDate());
        assertNull(detail.lockIn());
        assertEquals(new BigDecimal("12.23"), detail.returns().return3y());
        assertEquals(new BigDecimal("0.72"), detail.returns().sharpeRatio());
        assertEquals(21, detail.returns().rank3y());
        assertEquals(2, detail.managers().size());
        assertEquals(LocalDate.of(2023, 12, 22), detail.managers().get(0).since());
        assertEquals(4, detail.holdings().size());
        assertEquals("HDFC Bank Ltd", detail.holdings().get(0).companyName());
        assertEquals(LocalDate.of(2026, 11, 30), detail.holdings().get(0).portfolioDate());
        assertTrue(detail.availableForInvestment());
        assertFalse(detail.rawJson().contains("historic_fund_expense"));
    }

    @Test
    void mapsTheRegularPlanAndPointsToItsDirectPlan() throws IOException {
        MutualFundDetail detail = GrowwMutualFundMapper.toDetail(fixture("scheme-detail-regular.json")).orElseThrow();

        assertEquals("Regular", detail.planType());
        assertEquals("122640", detail.schemeCode());
        assertEquals("122639", detail.directSchemeCode());
        assertEquals(new BigDecimal("1.29"), detail.expenseRatio());
        assertFalse(detail.availableForInvestment());
    }

    @Test
    void anAnswerWithoutSchemeCodeMeansGrowwKnowsNoSuchPlan() throws IOException {
        assertTrue(GrowwMutualFundMapper.toDetail(objectMapper.readTree("{\"scheme_code\":null,\"search_id\":\"x\"}")).isEmpty());
    }

    @Test
    void readsGrowwsDateFormatsAndLockIns() throws IOException {
        assertEquals(LocalDate.of(2026, 12, 1), GrowwMutualFundMapper.date("1-Dec-2026"));
        assertEquals(LocalDate.of(2025, 7, 3), GrowwMutualFundMapper.date("2025-07-03"));
        assertEquals(LocalDate.of(2026, 11, 30), GrowwMutualFundMapper.date("2026-11-29T18:30:00.000Z"));
        assertNull(GrowwMutualFundMapper.date("soon"));
        assertEquals("3 years", GrowwMutualFundMapper.lockIn(objectMapper.readTree("{\"years\":3,\"months\":null}")));
        assertEquals("1 year 6 months", GrowwMutualFundMapper.lockIn(objectMapper.readTree("{\"years\":1,\"months\":6}")));
    }
}
