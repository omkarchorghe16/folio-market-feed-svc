package com.stocknews.ai;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AiModelUsageRepository extends JpaRepository<AiModelUsage, Long> {

    Optional<AiModelUsage> findByProviderAndModel(AiProvider provider, String model);
}
