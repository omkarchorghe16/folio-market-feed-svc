package com.stocknews.mutualfund;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A mutual fund house (asset management company), such as PPFAS Mutual Fund. Amounts are in crores of rupees. */
@Entity
@Table(name = "mf_amcs")
@Getter
@Setter
public class MfAmc {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "amc_id")
    private Integer id;

    /** The provider's short code, such as PPFAS or SBI. */
    @Column(name = "code", nullable = false, unique = true, length = 60)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "aum_crore", precision = 18, scale = 2)
    private BigDecimal aumCrore;

    @Column(name = "amc_rank")
    private Integer rank;

    @Column(name = "launch_date")
    private LocalDate launchDate;

    @Column(name = "website", length = 300)
    private String website;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "logo_url", length = 300)
    private String logoUrl;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
