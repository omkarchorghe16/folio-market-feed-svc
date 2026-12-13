package com.stocknews.research;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "us_industry_analyses",
        uniqueConstraints = @UniqueConstraint(columnNames = {"industry_id", "provider"}))
public class UsIndustryAnalysis extends IndustryAnalysis {
}
