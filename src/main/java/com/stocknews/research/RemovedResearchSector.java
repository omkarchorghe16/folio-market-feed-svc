package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A built-in sector an admin removed. {@link ResearchSectorSeeder} adds the missing sectors of the starter lists at every
 * start-up, so without this record a removed built-in sector would come back at the next restart.
 */
@Entity
@Table(name = "removed_research_sectors", uniqueConstraints = @UniqueConstraint(columnNames = {"market", "sector_key"}))
@Getter
@NoArgsConstructor
public class RemovedResearchSector {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Enumerated(EnumType.STRING)
    @Column(name = "market", nullable = false, length = 10)
    private SectorMarket market;

    /** The sector name in lower case, so spelling in capitals does not matter. */
    @Column(name = "sector_key", nullable = false, length = 100)
    private String key;

    public RemovedResearchSector(SectorMarket market, String key) {
        this.market = market;
        this.key = key;
    }
}
