package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.TestRicashApplication;
import com.rslima.ricash.ledgers.DateRanges;
import com.rslima.ricash.sql.SqlFiles;
import com.rslima.ricash.testsupport.DbFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deliberately NOT @Transactional: the concurrency test needs a second
 * transaction that commits independently, which a test-managed transaction
 * would hide.
 */
@SpringBootTest
@Import(TestRicashApplication.class)
class EnvelopeAllocationJdbcRepositoryTest {

    private static final String ENVELOPE_ID = "envelope-1";
    private static final Instant CREATED = Instant.parse("2026-03-01T10:00:00Z");
    private static final Instant EDITED = Instant.parse("2026-03-05T18:30:00Z");

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private SqlFiles sqlFiles;

    @Autowired
    private DateRanges dateRanges;

    @Autowired
    private DataSource dataSource;

    private EnvelopeAllocationJdbcRepository repository;

    @BeforeEach
    void setUp() {
        repository = new EnvelopeAllocationJdbcRepository(jdbcClient, sqlFiles, dateRanges);
        var fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser("user-1");
        fixtures.insertLedger("ledger-1", "user-1", "Ledger", "BRL");
        fixtures.insertEnvelope(ENVELOPE_ID, "ledger-1", "Groceries", "BRL");
    }

    @Test
    void upsert_newAllocation_stampsBothTimestampsWithNow() {
        var allocation = repository.upsert(ENVELOPE_ID, 2026, 3, new BigDecimal("500.00"), "March budget", CREATED);

        assertThat(allocation.allocatedAmount()).isEqualByComparingTo("500.00");
        assertThat(allocation.notes()).isEqualTo("March budget");
        assertThat(allocation.createdAt()).isEqualTo(CREATED);
        assertThat(allocation.updatedAt()).isEqualTo(CREATED);
    }

    @Test
    void upsert_existingAllocation_keepsIdAndCreatedAt_andAdvancesUpdatedAt() {
        var original = repository.upsert(ENVELOPE_ID, 2026, 3, new BigDecimal("500.00"), "March budget", CREATED);

        var updated = repository.upsert(ENVELOPE_ID, 2026, 3, new BigDecimal("650.00"), "Raised", EDITED);

        assertThat(updated.id()).isEqualTo(original.id());
        assertThat(updated.allocatedAmount()).isEqualByComparingTo("650.00");
        assertThat(updated.notes()).isEqualTo("Raised");
        assertThat(updated.createdAt()).isEqualTo(CREATED);
        assertThat(updated.updatedAt()).isEqualTo(EDITED);
        assertThat(repository.findByEnvelopeId(ENVELOPE_ID)).hasSize(1);
    }

    /**
     * Two allocations of the same envelope-month racing (a double-submitted
     * form): another transaction inserts the row and commits only once our
     * upsert is already waiting on it. The upsert must then update that row
     * rather than fail on the unique (envelope_id, period_year, period_month) key.
     */
    @Test
    void upsert_concurrentInsertOfTheSamePeriod_updatesThatRowInsteadOfFailing() throws Exception {
        // Resource order matters: the connection closes (rolling back) before
        // the executor waits for the upsert, so a failing test cannot hang.
        try (var upserter = Executors.newSingleThreadExecutor();
             var other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try (var insert = other.prepareStatement("""
                    INSERT INTO envelope_allocations
                        (id, envelope_id, period_year, period_month, allocated_amount, notes, created_at, updated_at)
                    VALUES ('other-allocation', ?, 2026, 3, 500.00, 'March budget', ?, ?)
                    """)) {
                insert.setString(1, ENVELOPE_ID);
                insert.setTimestamp(2, Timestamp.from(CREATED));
                insert.setTimestamp(3, Timestamp.from(CREATED));
                insert.executeUpdate();
            }

            var upsert = upserter.submit(() ->
                    repository.upsert(ENVELOPE_ID, 2026, 3, new BigDecimal("650.00"), "Raised", EDITED));
            awaitBlockedOrDone(upsert);
            other.commit();

            var updated = upsert.get(10, TimeUnit.SECONDS);
            assertThat(updated.id()).isEqualTo("other-allocation");
            assertThat(updated.allocatedAmount()).isEqualByComparingTo("650.00");
            assertThat(updated.notes()).isEqualTo("Raised");
            assertThat(updated.createdAt()).isEqualTo(CREATED);
            assertThat(updated.updatedAt()).isEqualTo(EDITED);
        }
        assertThat(repository.findByEnvelopeId(ENVELOPE_ID)).hasSize(1);
    }

    /** Waits until some backend waits on a lock (the upsert on the uncommitted row), or the upsert ended early. */
    private void awaitBlockedOrDone(Future<?> upsert) throws InterruptedException {
        final var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!upsert.isDone()
                && jdbcClient.sql("SELECT COUNT(*) FROM pg_locks WHERE NOT granted").query(Long.class).single() == 0) {
            assertThat(System.nanoTime()).as("upsert never blocked on the concurrent insert").isLessThan(deadline);
            Thread.sleep(10);
        }
    }
}
