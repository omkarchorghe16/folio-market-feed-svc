package com.stocknews.research;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IndiaIndustryAnalysisRepository extends JpaRepository<IndiaIndustryAnalysis, Integer> {

    List<IndiaIndustryAnalysis> findByIndustryId(Integer industryId);

    List<IndiaIndustryAnalysis> findByIndustryIdIn(Collection<Integer> industryIds);

    Optional<IndiaIndustryAnalysis> findByIndustryIdAndProvider(Integer industryId, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteByIndustryIdAndProviderNot(Integer industryId, AiProvider provider);

    List<IndiaIndustryAnalysis> findTop40ByOrderByGeneratedAtDesc();
}
