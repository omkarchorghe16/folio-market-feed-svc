package com.stocknews.research;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "india_research_industries",
        uniqueConstraints = @UniqueConstraint(columnNames = {"sector_id", "industry_name"}))
public class IndiaResearchIndustry extends ResearchIndustry {
}
