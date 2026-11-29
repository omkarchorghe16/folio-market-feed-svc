package com.stocknews.repository;

import com.stocknews.model.AiApiCall;
import com.stocknews.model.AiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface AiApiCallRepository extends JpaRepository<AiApiCall, Long> {

    long countByProviderAndCalledAtAfter(AiProvider provider, Instant after);
}
