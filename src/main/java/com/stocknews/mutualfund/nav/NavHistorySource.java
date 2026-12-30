package com.stocknews.mutualfund.nav;

import com.stocknews.mutualfund.MutualFundSourceException;

/** Where past NAVs come from (today mfapi.in, which republishes AMFI's). */
public interface NavHistorySource {

    /**
     * Every known NAV of the plan with this AMFI scheme code, never empty.
     *
     * @throws MutualFundSourceException when the provider gives no usable answer or knows no NAV of the plan
     */
    NavHistory fetchHistory(String schemeCode);
}
