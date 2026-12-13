package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * A mutual fund category, such as Flexi Cap, in its group (Equity, Debt, Hybrid, Commodities or Other). categoryKey is
 * the group and the name as one lower-case slug ("equity-flexi-cap"); the app and the saved favorites use it.
 */
@Entity
@Table(name = "mf_categories")
@Getter
@Setter
public class MfCategory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "category_id")
    private Integer id;

    @Column(name = "category_key", nullable = false, unique = true, length = 120)
    private String categoryKey;

    @Column(name = "group_name", nullable = false, length = 40)
    private String groupName;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "helper_text", length = 500)
    private String helperText;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "tax_impact", columnDefinition = "text")
    private String taxImpact;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
