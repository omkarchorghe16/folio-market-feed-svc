package com.stocknews.repository;

import com.stocknews.model.AiProvider;
import com.stocknews.model.CryptoAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CryptoAnalysisRepository extends JpaRepository<CryptoAnalysis, Integer> {

    List<CryptoAnalysis> findBySubjectKey(String subjectKey);

    Optional<CryptoAnalysis> findBySubjectKeyAndProvider(String subjectKey, AiProvider provider);
}
