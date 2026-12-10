package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.TestRicashApplication;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * V16 turns the global manual exchange rates into per-user rows. Runs the
 * migration on a scratch database in the test container, seeded at V15 with
 * rates as they were before, so the app's own database stays untouched.
 */
@SpringBootTest
@Import(TestRicashApplication.class)
class PerUserManualExchangeRatesMigrationTest {

    private static final String SCRATCH_DB = "v16_migration";

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private JdbcClient appJdbcClient;

    private JdbcClient scratch;
    private Flyway flywayToV15;
    private Flyway flywayToLatest;

    @BeforeEach
    void createScratchDatabase() {
        appJdbcClient.sql("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)").update();
        appJdbcClient.sql("CREATE DATABASE " + SCRATCH_DB).update();

        var url = "jdbc:postgresql://%s:%d/%s".formatted(
                postgres.getHost(), postgres.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), SCRATCH_DB);
        var dataSource = new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword());
        scratch = JdbcClient.create(dataSource);
        flywayToV15 = Flyway.configure().dataSource(dataSource).target("15").load();
        flywayToLatest = Flyway.configure().dataSource(dataSource).load();
    }

    @AfterEach
    void dropScratchDatabase() {
        appJdbcClient.sql("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)").update();
    }

    @Test
    void manualRatesBecomeOneOwnedCopyPerUser_providerRatesStayShared() {
        flywayToV15.migrate();
        scratch.sql("INSERT INTO users (id) VALUES ('alice'), ('bob')").update();
        scratch.sql("""
                INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, created_at)
                VALUES ('manual-1', 'USD', 'BRL', 5.60, DATE '2026-07-14', 'MANUAL', TIMESTAMP '2026-07-14 10:00'),
                       ('provider-1', 'USD', 'BRL', 5.70, DATE '2026-07-13', 'EXTERNAL_API', TIMESTAMP '2026-07-13 21:00')
                """).update();

        flywayToLatest.migrate();

        assertThat(scratch.sql("""
                        SELECT user_id, rate, effective_date::text AS day, created_at::text AS created
                        FROM exchange_rates WHERE source = 'MANUAL' ORDER BY user_id
                        """)
                .query((rs, n) -> tuple(rs.getString("user_id"), rs.getBigDecimal("rate"),
                        rs.getString("day"), rs.getString("created")))
                .list())
                .containsExactly(
                        tuple("alice", new BigDecimal("5.600000"), "2026-07-14", "2026-07-14 10:00:00"),
                        tuple("bob", new BigDecimal("5.600000"), "2026-07-14", "2026-07-14 10:00:00"));
        // The ownerless original is gone; the copies have fresh ids.
        assertThat(scratch.sql("SELECT COUNT(*) FROM exchange_rates WHERE id = 'manual-1'")
                .query(Long.class).single()).isZero();
        assertThat(scratch.sql("SELECT id, user_id FROM exchange_rates WHERE source = 'EXTERNAL_API'")
                .query((rs, n) -> tuple(rs.getString("id"), rs.getString("user_id")))
                .list())
                .containsExactly(tuple("provider-1", null));
    }

    @Test
    void theSchemaKeepsOwnersAndUniquenessApart() {
        flywayToLatest.migrate();
        scratch.sql("INSERT INTO users (id) VALUES ('alice'), ('bob')").update();
        scratch.sql("""
                INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, user_id)
                VALUES ('p', 'USD', 'BRL', 5.70, DATE '2026-07-14', 'EXTERNAL_API', NULL),
                       ('a', 'USD', 'BRL', 5.60, DATE '2026-07-14', 'MANUAL', 'alice'),
                       ('b', 'USD', 'BRL', 5.50, DATE '2026-07-14', 'MANUAL', 'bob')
                """).update();

        // A second provider rate, or a second rate of one user, for the same pair and day.
        assertThatThrownBy(() -> insert("p2", "EXTERNAL_API", null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert("a2", "MANUAL", "alice"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // A manual rate needs an owner; a provider rate has none.
        assertThatThrownBy(() -> insert("orphan", "MANUAL", null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert("owned", "EXTERNAL_API", "alice"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // The owner must exist.
        assertThatThrownBy(() -> insert("ghost", "MANUAL", "nobody"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insert(String id, String source, String userId) {
        scratch.sql("""
                        INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, user_id)
                        VALUES (:id, 'USD', 'BRL', 1, DATE '2026-07-14', :source, :userId)
                        """)
                .param("id", id)
                .param("source", source)
                .param("userId", userId, java.sql.Types.VARCHAR)
                .update();
    }
}
