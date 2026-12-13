package com.stocknews.repository;

import com.stocknews.model.MfAmc;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MfAmcRepository extends JpaRepository<MfAmc, Integer> {
    Optional<MfAmc> findByCode(String code);
}
