package com.stocknews.ai;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface RawAnswerRepository extends JpaRepository<RawAnswer, Integer> {

    Optional<RawAnswer> findByKindAndSubjectAndProvider(String kind, String subject, String provider);

    @Transactional
    void deleteByKindAndSubjectAndProviderNot(String kind, String subject, String provider);

    Optional<RawAnswer> findFirstByKindAndProviderAndGeneratedAt(String kind, String provider, Instant generatedAt);
}
