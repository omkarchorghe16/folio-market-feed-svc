package com.stocknews.research;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "india_industry_analyses",
        uniqueConstraints = @UniqueConstraint(columnNames = {"industry_id", "provider"}))
public class IndiaIndustryAnalysis extends IndustryAnalysis {
}
