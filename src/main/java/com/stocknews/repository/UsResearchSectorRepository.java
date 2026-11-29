package com.stocknews.repository;

import com.stocknews.model.UsResearchSector;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UsResearchSectorRepository extends JpaRepository<UsResearchSector, Integer> {

    List<UsResearchSector> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);
}
