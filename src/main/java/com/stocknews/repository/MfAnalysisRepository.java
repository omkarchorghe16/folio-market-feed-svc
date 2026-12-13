package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.MfAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MfAnalysisRepository extends JpaRepository<MfAnalysis, Integer> {

    List<MfAnalysis> findBySubjectKey(String subjectKey);

    Optional<MfAnalysis> findBySubjectKeyAndProvider(String subjectKey, AiProvider provider);
}
