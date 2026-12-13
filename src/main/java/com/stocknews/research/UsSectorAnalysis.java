package com.stocknews.research;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "us_sector_analyses",
        uniqueConstraints = @UniqueConstraint(columnNames = {"sector_id", "provider"}))
public class UsSectorAnalysis extends SectorAnalysis {
}
