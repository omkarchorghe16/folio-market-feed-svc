package com.stocknews.repository;

import com.stocknews.model.MfHolding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface MfHoldingRepository extends JpaRepository<MfHolding, Integer> {

    List<MfHolding> findByFundIdOrderByWeightPercentDesc(Integer fundId);

    @Modifying
    @Query("delete from MfHolding holding where holding.fundId = :fundId")
    void deleteByFundId(Integer fundId);
}
