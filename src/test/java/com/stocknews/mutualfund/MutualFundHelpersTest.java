package com.stocknews.mutualfund;

import com.stocknews.dto.MutualFundCatalogDtos.FundRow;
import com.stocknews.dto.MutualFundCatalogDtos.Share;
import com.stocknews.model.MfHolding;
import com.stocknews.mutualfund.MutualFundCatalogService.SortKey;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MutualFundHelpersTest {

    @Test
    void categoryKeysAreStableSlugs() {
        assertEquals("equity-flexi-cap", CategoryKeys.keyOf("Equity", "Flexi Cap"));
        assertEquals("debt-banking-and-psu", CategoryKeys.keyOf("Debt", "Banking & PSU"));
        assertEquals("Other", CategoryKeys.groupOf(null));
        assertEquals("Equity", CategoryKeys.nameOf("Equity", " "));
        assertEquals(true, CategoryKeys.keyOf("Hybrid", "Dynamic Asset Allocation").matches(CategoryKeys.PATTERN));
    }

    @Test
    void allocationsAddUpHoldingsLargestFirst() {
        List<MfHolding> holdings = List.of(holding("Banks", "EQUITY", "8.5"), holding("IT", "Equity", "3"),
                holding("Banks", "EQUITY", "6"), holding(null, "CASH", "4"), holding("Gilt", "DEBT", null));

        assertEquals(List.of(new Share("Banks", new BigDecimal("14.50")), new Share("Other", new BigDecimal("4.00")),
                new Share("IT", new BigDecimal("3.00"))), HoldingAllocations.bySector(holdings));
        assertEquals(List.of(new Share("Equity", new BigDecimal("17.50")), new Share("Cash", new BigDecimal("4.00"))),
                HoldingAllocations.byAssetClass(holdings));
    }

    @Test
    void sortingPutsMissingValuesLastInBothDirections() {
        FundRow a = row("A", "1.0");
        FundRow b = row("B", null);
        FundRow c = row("C", "2.0");

        assertEquals(List.of("A", "C", "B"), Stream.of(a, b, c)
                .sorted(MutualFundCatalogService.comparator(SortKey.EXPENSE_RATIO, true)).map(FundRow::name).toList());
        assertEquals(List.of("C", "A", "B"), Stream.of(a, b, c)
                .sorted(MutualFundCatalogService.comparator(SortKey.EXPENSE_RATIO, false)).map(FundRow::name).toList());
    }

    private static MfHolding holding(String sector, String nature, String weight) {
        MfHolding holding = new MfHolding();
        holding.setSectorName(sector);
        holding.setNatureName(nature);
        holding.setWeightPercent(weight == null ? null : new BigDecimal(weight));
        return holding;
    }

    private static FundRow row(String name, String expense) {
        return new FundRow(name, name, name, "X", "X", "k", "K", "Equity", null,
                expense == null ? null : new BigDecimal(expense), null, null, null, null, null, null, null, null, null);
    }
}
