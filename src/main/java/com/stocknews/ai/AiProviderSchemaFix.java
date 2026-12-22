package com.stocknews.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * This service has no migrations: Hibernate creates tables from the entities and only adds missing ones. On PostgreSQL it
 * writes {@code check (provider in ('GEMINI','GROQ'))} on every provider column, and never changes it later. A database made
 * before Claude existed would therefore refuse a CLAUDE row. At start this widens every such check to include all providers.
 * It does nothing on a database without such a check (a new one, or H2), and again on every later start.
 */
@Component
@Slf4j
public class AiProviderSchemaFix implements ApplicationRunner {
    private static final Pattern COLUMN = Pattern.compile("^CHECK \\(+\\(?\"?(\\w+)\"?\\)?(?:::text)? = ANY");

    private final JdbcTemplate jdbc;

    public AiProviderSchemaFix(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            fix();
        } catch (RuntimeException exception) {
            // The service still starts: Gemini and Groq do not need the change; only a Claude row would be refused.
            log.error("Could not widen the provider checks for Claude: exceptionType={}", exception.getClass().getSimpleName());
        }
    }

    /** The number of checks changed. */
    public int fix() {
        boolean postgres = Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection ->
                "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())));
        if (!postgres) {
            return 0;
        }
        List<Map<String, Object>> old = jdbc.queryForList("""
                select c.conrelid::regclass::text as table_name, quote_ident(c.conname) as name,
                       pg_get_constraintdef(c.oid) as definition
                from pg_constraint c
                where c.contype = 'c'
                  and pg_get_constraintdef(c.oid) like '%''GEMINI''%'
                  and pg_get_constraintdef(c.oid) not like '%''CLAUDE''%'
                """);
        String values = String.join(", ", java.util.Arrays.stream(AiProvider.values()).map(p -> "'" + p.name() + "'").toList());
        int changed = 0;
        for (Map<String, Object> row : old) {
            Matcher column = COLUMN.matcher(String.valueOf(row.get("definition")));
            if (!column.find()) {
                log.warn("A provider check was left as it is: its definition is not the usual one (constraint={})", row.get("name"));
                continue;
            }
            jdbc.execute("alter table " + row.get("table_name") + " drop constraint " + row.get("name")
                    + ", add constraint " + row.get("name") + " check (" + column.group(1) + " in (" + values + "))");
            log.info("Widened a provider check for Claude: table={} constraint={}", row.get("table_name"), row.get("name"));
            changed++;
        }
        return changed;
    }
}
