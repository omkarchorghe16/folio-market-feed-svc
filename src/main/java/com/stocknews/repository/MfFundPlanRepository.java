package com.stocknews.repository;

import com.stocknews.model.MfFundPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MfFundPlanRepository extends JpaRepository<MfFundPlan, Integer> {

    Optional<MfFundPlan> findBySchemeCode(String schemeCode);

    List<MfFundPlan> findByFundIdOrderByPlanTypeAsc(Integer fundId);
}
