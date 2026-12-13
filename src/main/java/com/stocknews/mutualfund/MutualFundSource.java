package com.stocknews.mutualfund;

import java.util.Optional;

/**
 * Where the mutual fund catalog comes from (today Groww). Keeping the provider behind this interface lets it be
 * replaced, for example by AMFI's official files, without touching the sync or the tables.
 */
public interface MutualFundSource {

    /** A short name for logs and messages, such as "Groww". */
    String name();

    /**
     * One page of the list of every fund the provider offers, pages counted from 0.
     *
     * @throws MutualFundSourceException when the provider gives no usable page
     */
    MutualFundListPage fetchListPage(int page, int size);

    /**
     * The full details of one fund plan, found by the provider's page id (slug); empty when the provider knows no
     * such plan.
     *
     * @throws MutualFundSourceException when the provider gives no usable answer
     */
    Optional<MutualFundDetail> fetchDetail(String slug);
}
