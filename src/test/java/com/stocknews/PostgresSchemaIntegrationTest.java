package com.stocknews;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stocknews.marketdata.symbols.ListedSymbolRepository;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import com.stocknews.marketdata.symbols.SymbolSource;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfile;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfileRepository;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfileRepository.ProfileFigures;
import com.stocknews.marketdata.us.fmp.FmpStockProfileRepository;
import com.stocknews.mutualfund.MfFundRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * This service has no migrations: Hibernate creates its tables from the entities (`ddl-auto: update`). This test lets it
 * do that on a throwaway PostgreSQL 16 in Docker, which fails when an entity maps to a table or column that PostgreSQL
 * refuses (H2 accepts more), and then runs the queries that use PostgreSQL-specific ordering. Skipped when Docker is not
 * running. Tagged `postgres`: `mvn verify -DexcludedGroups=postgres` leaves it out (see the excludedGroups property in pom.xml).
 */
@Tag("postgres")
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=update",
        "spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
})
class PostgresSchemaIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MfFundRepository funds;

    @Autowired
    private ListedSymbolRepository listedSymbols;

    @Autowired
    private FinnhubStockProfileRepository profiles;

    @Autowired
    private FinnhubMarketDataRepository marketData;

    @Autowired
    private FmpStockProfileRepository fmpProfiles;

    @Test
    void readsOnlyTheFiguresOfACompany() {
        FinnhubStockProfile profile = new FinnhubStockProfile();
        profile.setSymbol("TEST");
        profile.setIndustry("Semiconductors");
        profile.setCurrency("USD");
        profile.setUpdatedAt(LocalDateTime.of(2026, 12, 31, 12, 0));
        profiles.saveAndFlush(profile);

        var figures = profiles.findFiguresBySymbolIn(List.of("TEST", "NONE"));
        assertEquals(List.of("Semiconductors"), figures.stream().map(ProfileFigures::industry).toList());
        assertEquals(0, marketData.findFiguresBySymbolIn(List.of("TEST")).size());
        assertEquals(0, fmpProfiles.findFiguresBySymbolIn(List.of("TEST")).size());
    }

    @Test
    void hibernateCreatesATableForEveryEntityOnPostgres() {
        int entities = entityManager.getMetamodel().getEntities().size();
        Integer tables = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_type = 'BASE TABLE' "
                        + "AND table_schema NOT IN ('pg_catalog', 'information_schema')",
                Integer.class);
        assertTrue(entities > 0);
        assertTrue(tables >= entities, "PostgreSQL has " + tables + " tables for " + entities + " entities");
    }

    @Test
    void aSymbolListIsReplacedOnPostgres() {
        ListedSymbolService symbols = new ListedSymbolService(listedSymbols, jdbc);
        ListedSymbolRow old = new ListedSymbolRow("OLD", "Old Limited", false, "NSE", "SM", "INE000A01010");
        ListedSymbolRow tac = new ListedSymbolRow("TAC", "TAC Infosec Limited", false, "NSE", "SM", "INE0SOY01013");
        symbols.replaceLists(Map.of(SymbolSource.NSE_SME, List.of(old)));
        symbols.replaceLists(Map.of(SymbolSource.NSE_SME, List.of(tac)));

        assertEquals(List.of(tac), symbols.findSymbols(SymbolMarket.INDIA));
    }

    @Test
    void theQueriesThatOrderNullsFirstRunOnPostgres() {
        assertEquals(0, funds.findListedIds().size());
        assertEquals(0, funds.findIdsNeedingDetails(Instant.parse("2026-12-13T05:00:00Z")).size());
    }
}
