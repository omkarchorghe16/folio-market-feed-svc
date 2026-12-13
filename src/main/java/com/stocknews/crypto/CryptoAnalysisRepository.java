package com.stocknews.crypto;

import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CryptoAnalysisRepository extends JpaRepository<CryptoAnalysis, Integer> {

    List<CryptoAnalysis> findBySubjectKey(String subjectKey);

    Optional<CryptoAnalysis> findBySubjectKeyAndProvider(String subjectKey, AiProvider provider);
}
