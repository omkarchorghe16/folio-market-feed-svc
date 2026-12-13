package com.stocknews.repository;

import com.stocknews.model.MfFundManager;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MfFundManagerRepository extends JpaRepository<MfFundManager, Integer> {
    Optional<MfFundManager> findByName(String name);
}
