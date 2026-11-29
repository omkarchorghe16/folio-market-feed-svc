package com.stocknews.repository;

import com.stocknews.model.UsResearchIndustry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UsResearchIndustryRepository extends JpaRepository<UsResearchIndustry, Integer> {

    List<UsResearchIndustry> findBySectorIdOrderByNameAsc(Integer sectorId);
}
