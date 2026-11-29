package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.IndiaIndustryAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IndiaIndustryAnalysisRepository extends JpaRepository<IndiaIndustryAnalysis, Integer> {

    List<IndiaIndustryAnalysis> findByIndustryId(Integer industryId);

    List<IndiaIndustryAnalysis> findByIndustryIdIn(Collection<Integer> industryIds);

    Optional<IndiaIndustryAnalysis> findByIndustryIdAndProvider(Integer industryId, AiProvider provider);
}
