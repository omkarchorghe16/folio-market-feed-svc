package com.stocknews.research;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "us_research_industries",
        uniqueConstraints = @UniqueConstraint(columnNames = {"sector_id", "industry_name"}))
public class UsResearchIndustry extends ResearchIndustry {
}
