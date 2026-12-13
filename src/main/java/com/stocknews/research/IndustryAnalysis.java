package com.stocknews.research;

import com.stocknews.ai.SavedAnalysis;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/** A saved analysis of one industry. Each market has its own table. */
@MappedSuperclass
@Getter
@Setter
public abstract class IndustryAnalysis extends SavedAnalysis {

    @Column(name = "industry_id", nullable = false)
    private Integer industryId;
}
