package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.TestRicashApplication;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * V18 makes envelope spending count in the envelope's currency: it stores the
 * converted amount for existing entries in neither the envelope's currency nor
 * converted into it, by the app's rate rules, and rebuilds
 * envelope_monthly_summary. Runs on a scratch database in the test container,
 * seeded at V17 and migrated to V18, so the app's own database stays untouched.
 */
@SpringBootTest
@Import(TestRicashApplication.class)
class EnvelopeSpendingMigrationTest {

    private static final String SCRATCH_DB = "v18_migration";

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private JdbcClient appJdbcClient;

    private JdbcClient scratch;
    private Flyway flywayToV17;
    private Flyway flywayToV18;

    @BeforeEach
    void createScratchDatabase() {
        appJdbcClient.sql("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)").update();
        appJdbcClient.sql("CREATE DATABASE " + SCRATCH_DB).update();

        var url = "jdbc:postgresql://%s:%d/%s".formatted(
                postgres.getHost(), postgres.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), SCRATCH_DB);
        var dataSource = new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword());
        scratch = JdbcClient.create(dataSource);
        flywayToV17 = Flyway.configure().dataSource(dataSource).target("17").load();
        // V18 as written: later migrations (V19 counts credits) change what it leaves.
        flywayToV18 = Flyway.configure().dataSource(dataSource).target("18").load();
    }

    @AfterEach
    void dropScratchDatabase() {
        appJdbcClient.sql("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)").update();
    }

    @Test
    void existingSpendingIsRecountedInTheEnvelopeCurrency() {
        flywayToV17.migrate();
        scratch.sql("""
                INSERT INTO users (id) VALUES ('alice'), ('bob');
                INSERT INTO ledgers (id, user_id, slug, name, currency, created_at)
                VALUES ('ledger', 'alice', 'main', 'Main', 'BRL', now());
                INSERT INTO accounts (id, ledger_id, slug, name, currency, type, status, created_at)
                VALUES ('food', 'ledger', 'food', 'Food', 'BRL', 'EXPENSE', 'ACTIVE', now()),
                       ('abroad', 'ledger', 'abroad', 'Abroad', 'USD', 'EXPENSE', 'ACTIVE', now());
                INSERT INTO envelopes (id, ledger_id, name, currency, type, status, created_at)
                VALUES ('groceries', 'ledger', 'Groceries', 'BRL', 'EXPENSE', 'ACTIVE', now());
                INSERT INTO transactions (id, ledger_id, description, date, created_at)
                VALUES ('march', 'ledger', 'March', DATE '2026-03-10', now()),
                       ('april', 'ledger', 'April', DATE '2026-04-02', now());

                -- USD/BRL: the latest provider rate on or before the date, not a later one
                -- GBP/BRL: only the inverse BRL/GBP is stored
                -- CHF/BRL: the owner's manual rate wins the tie with the provider's;
                --          another user's later rate is not theirs to use
                -- JPY/BRL: nothing stored
                INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, user_id, created_at)
                VALUES ('usd-1', 'USD', 'BRL', 5.0, DATE '2026-03-01', 'EXTERNAL_API', NULL, now()),
                       ('usd-2', 'USD', 'BRL', 5.5, DATE '2026-03-15', 'EXTERNAL_API', NULL, now()),
                       ('brl-gbp', 'BRL', 'GBP', 0.15, DATE '2026-03-01', 'EXTERNAL_API', NULL, now()),
                       ('chf-p', 'CHF', 'BRL', 6.0, DATE '2026-03-08', 'EXTERNAL_API', NULL, now()),
                       ('chf-a', 'CHF', 'BRL', 6.2, DATE '2026-03-08', 'MANUAL', 'alice', now()),
                       ('chf-b', 'CHF', 'BRL', 9.9, DATE '2026-03-09', 'MANUAL', 'bob', now());

                INSERT INTO transaction_entries (id, transaction_id, account_id, amount, type, currency, to_amount, to_currency, envelope_id)
                VALUES ('in-brl',   'march', 'food',   100.00, 'DEBIT',  'BRL', NULL,  NULL,  'groceries'),
                       ('to-brl',   'march', 'food',    10.00, 'DEBIT',  'EUR', 60.00, 'BRL', 'groceries'),
                       ('usd',      'march', 'abroad',  20.00, 'DEBIT',  'USD', NULL,  NULL,  'groceries'),
                       ('gbp',      'march', 'abroad',  10.00, 'DEBIT',  'GBP', 12.50, 'USD', 'groceries'),
                       ('chf',      'march', 'abroad',  10.00, 'DEBIT',  'CHF', 11.00, 'USD', 'groceries'),
                       ('jpy',      'march', 'abroad', 1000.00, 'DEBIT', 'JPY', 6.50,  'USD', 'groceries'),
                       ('refund',   'march', 'abroad',  15.00, 'CREDIT', 'USD', NULL,  NULL,  'groceries'),
                       ('april-in', 'april', 'food',    30.00, 'DEBIT',  'BRL', NULL,  NULL,  'groceries');
                """).update();

        flywayToV18.migrate();

        assertThat(scratch.sql("""
                        SELECT id, envelope_amount FROM transaction_entries
                        WHERE envelope_amount IS NOT NULL ORDER BY id
                        """)
                .query((rs, n) -> tuple(rs.getString("id"), rs.getBigDecimal("envelope_amount")))
                .list())
                .containsExactly(
                        tuple("chf", new BigDecimal("62.00")),   // 10 x 6.2, alice's own rate
                        tuple("gbp", new BigDecimal("66.67")),   // 10 x round(1 / 0.15, 6)
                        tuple("usd", new BigDecimal("100.00"))); // 20 x 5.0

        // March: 100 + 60 + 100 + 66.67 + 62 (JPY has no rate; the CREDIT is no spending)
        assertThat(scratch.sql("""
                        SELECT period_month, currency, spent_total FROM envelope_monthly_summary
                        WHERE envelope_id = 'groceries' ORDER BY period_year, period_month
                        """)
                .query((rs, n) -> tuple(rs.getInt("period_month"), rs.getString("currency"),
                        rs.getBigDecimal("spent_total")))
                .list())
                .containsExactly(
                        tuple(3, "BRL", new BigDecimal("388.67")),
                        tuple(4, "BRL", new BigDecimal("30.00")));
    }

    @Test
    void theTriggerKeepsTheRebuiltSummaryInStep() {
        flywayToV17.migrate();
        scratch.sql("""
                INSERT INTO users (id) VALUES ('alice');
                INSERT INTO ledgers (id, user_id, slug, name, currency, created_at)
                VALUES ('ledger', 'alice', 'main', 'Main', 'BRL', now());
                INSERT INTO accounts (id, ledger_id, slug, name, currency, type, status, created_at)
                VALUES ('abroad', 'ledger', 'abroad', 'Abroad', 'USD', 'EXPENSE', 'ACTIVE', now());
                INSERT INTO envelopes (id, ledger_id, name, currency, type, status, created_at)
                VALUES ('groceries', 'ledger', 'Groceries', 'BRL', 'EXPENSE', 'ACTIVE', now());
                INSERT INTO transactions (id, ledger_id, description, date, created_at)
                VALUES ('march', 'ledger', 'March', DATE '2026-03-10', now());
                INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, created_at)
                VALUES ('usd', 'USD', 'BRL', 5.0, DATE '2026-03-01', 'EXTERNAL_API', now());
                INSERT INTO transaction_entries (id, transaction_id, account_id, amount, type, currency, envelope_id)
                VALUES ('usd', 'march', 'abroad', 20.00, 'DEBIT', 'USD', 'groceries');
                """).update();

        flywayToV18.migrate();
        // Deleting the backfilled entry removes exactly what the rebuild counted.
        scratch.sql("DELETE FROM transaction_entries WHERE id = 'usd'").update();

        assertThat(scratch.sql("SELECT COALESCE(SUM(spent_total), 0) FROM envelope_monthly_summary")
                .query(BigDecimal.class).single()).isEqualByComparingTo("0");
    }
}
