package com.stocknews.repository;

import com.stocknews.model.IndiaResearchSector;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IndiaResearchSectorRepository extends JpaRepository<IndiaResearchSector, Integer> {

    List<IndiaResearchSector> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);
}
