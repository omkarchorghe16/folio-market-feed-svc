package com.stocknews.crypto;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CryptoAnalysisRepository extends JpaRepository<CryptoAnalysis, Integer> {

    List<CryptoAnalysis> findBySubjectKey(String subjectKey);

    Optional<CryptoAnalysis> findBySubjectKeyAndProvider(String subjectKey, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteBySubjectKeyAndProviderNot(String subjectKey, AiProvider provider);

    List<CryptoAnalysis> findTop40ByOrderByGeneratedAtDesc();
}
