package com.stocknews.mutualfund;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MfCategoryRepository extends JpaRepository<MfCategory, Integer> {
    Optional<MfCategory> findByCategoryKey(String categoryKey);
}
