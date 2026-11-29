package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.UsSectorAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UsSectorAnalysisRepository extends JpaRepository<UsSectorAnalysis, Integer> {

    List<UsSectorAnalysis> findBySectorId(Integer sectorId);

    Optional<UsSectorAnalysis> findBySectorIdAndProvider(Integer sectorId, AiProvider provider);
}
