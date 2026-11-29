package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.IndiaSectorAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IndiaSectorAnalysisRepository extends JpaRepository<IndiaSectorAnalysis, Integer> {

    List<IndiaSectorAnalysis> findBySectorId(Integer sectorId);

    Optional<IndiaSectorAnalysis> findBySectorIdAndProvider(Integer sectorId, AiProvider provider);
}
