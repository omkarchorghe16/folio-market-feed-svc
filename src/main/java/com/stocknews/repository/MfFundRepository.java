package com.stocknews.repository;

import com.stocknews.model.MfFund;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MfFundRepository extends JpaRepository<MfFund, Integer> {

    Optional<MfFund> findBySchemeCode(String schemeCode);

    long countByListedTrueAndDetailSyncedAtIsNotNull();

    /** Every listed fund with its fund house and category, for the read cache. */
    @EntityGraph(attributePaths = {"amc", "category"})
    List<MfFund> findByListedTrue();

    /** Listed funds whose details are missing or older than the given time, those never fetched first. */
    @Query("select fund.id from MfFund fund where fund.listed = true and (fund.detailSyncedAt is null "
            + "or fund.detailSyncedAt < :before) order by fund.detailSyncedAt asc nulls first, fund.id asc")
    List<Integer> findIdsNeedingDetails(Instant before);

    @Query("select fund.id from MfFund fund where fund.listed = true order by fund.detailSyncedAt asc nulls first, fund.id asc")
    List<Integer> findListedIds();
}
