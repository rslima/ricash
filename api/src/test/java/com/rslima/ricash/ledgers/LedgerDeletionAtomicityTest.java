package com.rslima.ricash.ledgers;

import com.rslima.ricash.TestRicashApplication;
import com.rslima.ricash.testsupport.DbFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Not {@code @Transactional}, so the service's own transaction commits or rolls
 * back for real. The database does not stop an entry of one ledger pointing at
 * another ledger's account (the services do); when stored data has one, the
 * delete fails part-way and must leave the ledger whole.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
class LedgerDeletionAtomicityTest {

    private static final String ALICE = "auth0|alice";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    private DbFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(ALICE);
        fixtures.insertLedgerWithEverything("alice-home", ALICE, "Home");
        fixtures.insertLedger("alice-trip", ALICE, "Trip", "BRL");
        fixtures.insertTransaction("trip-tx", "alice-trip", "Cross-ledger", LocalDate.of(2026, 7, 20));
        fixtures.insertEntry("trip-tx", "alice-home-checking", "5.00", "DEBIT", "BRL");
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanAll();
    }

    @Test
    void delete_failingPartWay_rollsBackEverything() throws Exception {
        final var before = fixtures.countRowsOfLedger("alice-home");

        mockMvc.perform(delete("/v1/ledgers/home").with(jwtFor(ALICE)))
                .andExpect(status().isConflict());

        // Entries and transactions went first, before the accounts failed; all are back.
        assertThat(fixtures.countRowsOfLedger("alice-home")).isEqualTo(before);
    }
}
