package com.stocknews.common.model;

/** Where the size of a company comes from (today NSE's daily file); the feature that needs it does not know the provider. */
public interface CompanyMarketCapSource {

    /** Every company with a known market value; empty while no daily file is saved. */
    CompanyMarketCaps findMarketCaps();
}
