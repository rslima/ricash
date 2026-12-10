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
 * V19 makes CREDIT entries tagged with an envelope count toward it: it stores
 * the converted amount for existing credits in neither the envelope's currency
 * nor converted into it, and rebuilds envelope_monthly_summary with a debit and
 * a credit total. Runs on a scratch database in the test container, seeded at
 * V18, so the app's own database stays untouched.
 */
@SpringBootTest
@Import(TestRicashApplication.class)
class EnvelopeCreditsMigrationTest {

    private static final String SCRATCH_DB = "v19_migration";

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private JdbcClient appJdbcClient;

    private JdbcClient scratch;
    private Flyway flywayToV18;
    private Flyway flywayToLatest;

    @BeforeEach
    void createScratchDatabase() {
        appJdbcClient.sql("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)").update();
        appJdbcClient.sql("CREATE DATABASE " + SCRATCH_DB).update();

        var url = "jdbc:postgresql://%s:%d/%s".formatted(
                postgres.getHost(), postgres.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), SCRATCH_DB);
        var dataSource = new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword());
        scratch = JdbcClient.create(dataSource);
        flywayToV18 = Flyway.configure().dataSource(dataSource).target("18").load();
        flywayToLatest = Flyway.configure().dataSource(dataSource).load();
    }

    @AfterEach
    void dropScratchDatabase() {
        appJdbcClient.sql("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)").update();
    }

    @Test
    void taggedCreditsAreCountedAndTheSummaryKeepsBothSides() {
        flywayToV18.migrate();
        scratch.sql("""
                INSERT INTO users (id) VALUES ('alice');
                INSERT INTO ledgers (id, user_id, slug, name, currency, created_at)
                VALUES ('ledger', 'alice', 'main', 'Main', 'BRL', now());
                INSERT INTO accounts (id, ledger_id, slug, name, currency, type, status, created_at)
                VALUES ('food', 'ledger', 'food', 'Food', 'BRL', 'EXPENSE', 'ACTIVE', now()),
                       ('abroad', 'ledger', 'abroad', 'Abroad', 'USD', 'EXPENSE', 'ACTIVE', now()),
                       ('salary', 'ledger', 'salary', 'Salary', 'BRL', 'INCOME', 'ACTIVE', now());
                INSERT INTO envelopes (id, ledger_id, name, currency, type, status, created_at)
                VALUES ('groceries', 'ledger', 'Groceries', 'BRL', 'EXPENSE', 'ACTIVE', now()),
                       ('pay', 'ledger', 'Pay', 'BRL', 'INCOME', 'ACTIVE', now());
                INSERT INTO transactions (id, ledger_id, description, date, created_at)
                VALUES ('march', 'ledger', 'March', DATE '2026-03-10', now());
                INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, created_at)
                VALUES ('usd', 'USD', 'BRL', 5.0, DATE '2026-03-01', 'EXTERNAL_API', now());

                INSERT INTO transaction_entries (id, transaction_id, account_id, amount, type, currency, to_amount, to_currency, envelope_id, envelope_amount)
                VALUES ('bought',      'march', 'food',     100.00, 'DEBIT',  'BRL', NULL, NULL,  'groceries', NULL),
                       ('bought-usd',  'march', 'abroad',    20.00, 'DEBIT',  'USD', NULL, NULL,  'groceries', 100.00),
                       ('refund',      'march', 'food',      30.00, 'CREDIT', 'BRL', NULL, NULL,  'groceries', NULL),
                       ('refund-usd',  'march', 'abroad',    10.00, 'CREDIT', 'USD', NULL, NULL,  'groceries', NULL),
                       ('refund-jpy',  'march', 'abroad',  1000.00, 'CREDIT', 'JPY', 6.50, 'USD', 'groceries', NULL),
                       ('salary',      'march', 'salary',  1000.00, 'CREDIT', 'BRL', NULL, NULL,  'pay',       NULL);
                """).update();

        flywayToLatest.migrate();

        // The USD refund is converted at the stored 5.0 rate; the JPY one has no rate.
        assertThat(scratch.sql("""
                        SELECT id, envelope_amount FROM transaction_entries
                        WHERE envelope_amount IS NOT NULL ORDER BY id
                        """)
                .query((rs, n) -> tuple(rs.getString("id"), rs.getBigDecimal("envelope_amount")))
                .list())
                .containsExactly(
                        tuple("bought-usd", new BigDecimal("100.00")),
                        tuple("refund-usd", new BigDecimal("50.00")));

        assertThat(scratch.sql("""
                        SELECT envelope_id, currency, spent_total, credit_total FROM envelope_monthly_summary
                        ORDER BY envelope_id
                        """)
                .query((rs, n) -> tuple(rs.getString("envelope_id"), rs.getString("currency"),
                        rs.getBigDecimal("spent_total"), rs.getBigDecimal("credit_total")))
                .list())
                .containsExactly(
                        tuple("groceries", "BRL", new BigDecimal("200.00"), new BigDecimal("80.00")),
                        tuple("pay", "BRL", new BigDecimal("0.00"), new BigDecimal("1000.00")));
    }
}
