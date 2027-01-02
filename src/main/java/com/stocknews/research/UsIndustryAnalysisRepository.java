package com.stocknews.research;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UsIndustryAnalysisRepository extends JpaRepository<UsIndustryAnalysis, Integer> {

    List<UsIndustryAnalysis> findByIndustryId(Integer industryId);

    List<UsIndustryAnalysis> findByIndustryIdIn(Collection<Integer> industryIds);

    Optional<UsIndustryAnalysis> findByIndustryIdAndProvider(Integer industryId, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteByIndustryIdAndProviderNot(Integer industryId, AiProvider provider);

    List<UsIndustryAnalysis> findTop40ByOrderByGeneratedAtDesc();
}
