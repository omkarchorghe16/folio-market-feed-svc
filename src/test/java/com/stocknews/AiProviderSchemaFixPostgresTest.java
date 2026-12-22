package com.stocknews;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stocknews.ai.AiProviderSchemaFix;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * A database made before Claude existed has {@code check (provider in ('GEMINI','GROQ'))} on its provider columns, which
 * Hibernate never changes. This makes such a database on a throwaway PostgreSQL 16 and checks that the fix at start lets a
 * CLAUDE row in, and that a database that is already right is left alone. Skipped when Docker is not running.
 */
@Tag("postgres")
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AiProviderSchemaFix.class)
// No test transaction: a refused insert would abort it, and the checks are changed with DDL.
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=update",
        "spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
})
class AiProviderSchemaFixPostgresTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AiProviderSchemaFix fix;

    private int providerChecks() {
        return jdbc.queryForObject("""
                select count(*) from pg_constraint c where c.contype = 'c'
                  and c.conrelid = 'ai_api_calls'::regclass and pg_get_constraintdef(c.oid) like '%''GEMINI''%'
                """, Integer.class);
    }

    @Test
    void aDatabaseFromBeforeClaudeTakesAClaudeRowAfterTheFix() {
        // What an old database has: the check with two providers.
        jdbc.execute("alter table ai_api_calls drop constraint if exists ai_api_calls_provider_check");
        jdbc.execute("delete from ai_api_calls");
        jdbc.execute("""
                do $$ declare n text; begin
                  for n in select conname from pg_constraint where contype = 'c' and conrelid = 'ai_api_calls'::regclass loop
                    execute 'alter table ai_api_calls drop constraint ' || quote_ident(n);
                  end loop;
                end $$
                """);
        jdbc.execute("alter table ai_api_calls add constraint ai_api_calls_provider_check check (provider in ('GEMINI','GROQ'))");
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("insert into ai_api_calls (provider, called_at) values ('CLAUDE', now())"));

        assertEquals(1, fix.fix());

        assertEquals(1, jdbc.update("insert into ai_api_calls (provider, called_at) values ('CLAUDE', now())"));
        assertEquals(1, providerChecks());
    }

    @Test
    void aDatabaseThatIsAlreadyRightIsLeftAlone() {
        fix.fix();
        assertEquals(0, fix.fix());
        assertTrue(jdbc.update("insert into ai_api_calls (provider, called_at) values ('GROQ', now())") == 1);
    }
}
