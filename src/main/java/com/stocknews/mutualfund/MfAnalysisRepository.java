package com.stocknews.mutualfund;

import org.springframework.transaction.annotation.Transactional;
import com.stocknews.ai.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MfAnalysisRepository extends JpaRepository<MfAnalysis, Integer> {

    List<MfAnalysis> findBySubjectKey(String subjectKey);

    Optional<MfAnalysis> findBySubjectKeyAndProvider(String subjectKey, AiProvider provider);

    /** Removes the other providers' analyses: a subject keeps only the newest one. */
    @Transactional
    void deleteBySubjectKeyAndProviderNot(String subjectKey, AiProvider provider);
}
