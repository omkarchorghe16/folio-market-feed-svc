package com.stocknews.research;

import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UsSectorAnalysisRepository extends JpaRepository<UsSectorAnalysis, Integer> {

    List<UsSectorAnalysis> findBySectorId(Integer sectorId);

    Optional<UsSectorAnalysis> findBySectorIdAndProvider(Integer sectorId, AiProvider provider);
}
