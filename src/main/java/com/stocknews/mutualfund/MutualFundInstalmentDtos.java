package com.stocknews.mutualfund;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class MutualFundInstalmentDtos {
    private MutualFundInstalmentDtos() {
    }

    /** The plans of a fund whose NAVs differ. */
    public enum PlanType { DIRECT, REGULAR }

    /** One monthly purchase: due on date, bought at the NAV of navDate (the same or the next working day). */
    public record Instalment(LocalDate date, LocalDate navDate, BigDecimal nav, BigDecimal amount, BigDecimal units) {
    }

    /** Oldest first. latestNavDate is the last day with a known NAV; a later instalment is not in the list yet. */
    public record InstalmentsResponse(String schemeCode, PlanType planType, LocalDate latestNavDate,
            List<Instalment> instalments) {
    }
}
