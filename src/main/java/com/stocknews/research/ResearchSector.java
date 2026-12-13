package com.stocknews.research;

import com.stocknews.sector.Sector;
import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * A sector of the research page, shared by all users. Each market has its own table. These are unrelated to
 * {@link Sector}, which groups stock tickers.
 */
@MappedSuperclass
@Getter
@Setter
public abstract class ResearchSector {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sector_id")
    private Integer id;

    @Column(name = "sector_name", nullable = false, unique = true, length = 100)
    private String name;

    @Column(name = "description", length = 300)
    private String description;

    /** True for the starter list shipped with the service, false for one a user added. */
    @Column(name = "is_built_in", nullable = false)
    private boolean builtIn;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
