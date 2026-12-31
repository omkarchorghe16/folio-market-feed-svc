package com.stocknews.marketdata.us.sec;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The shares a fund held on the day of its report, largest first. Bonds, cash and derivatives are left out. */
public record FundPortfolio(LocalDate reportDate, List<Company> companies) {
    /** A fund that files no portfolio, such as a silver trust. */
    static final FundPortfolio NONE = new FundPortfolio(null, List.of());

    /**
     * One holding. ids are what the company is known by in any fund's report (its ticker, legal entity identifier and the
     * issuer part of its CUSIP), as far as the fund gave them; names are written differently by every fund.
     */
    public record Company(String name, List<String> ids, BigDecimal weightPercent) {
    }
}
