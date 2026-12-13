package com.stocknews.research;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IndiaResearchIndustryRepository extends JpaRepository<IndiaResearchIndustry, Integer> {

    List<IndiaResearchIndustry> findBySectorIdOrderByNameAsc(Integer sectorId);
}
