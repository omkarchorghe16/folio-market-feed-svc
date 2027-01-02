package com.stocknews.research;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IndiaSectorAnalysisRepository extends JpaRepository<IndiaSectorAnalysis, Integer> {

    List<IndiaSectorAnalysis> findBySectorId(Integer sectorId);

    Optional<IndiaSectorAnalysis> findBySectorIdAndProvider(Integer sectorId, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteBySectorIdAndProviderNot(Integer sectorId, AiProvider provider);

    List<IndiaSectorAnalysis> findTop40ByOrderByGeneratedAtDesc();
}
