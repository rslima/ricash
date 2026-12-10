package com.rslima.ricash.ledgers;

import com.rslima.ricash.TestRicashApplication;
import com.rslima.ricash.testsupport.DbFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class LedgerDeletionTest {

    private static final String ALICE = "auth0|alice";
    private static final String BOB = "auth0|bob";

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
        fixtures.insertUser(BOB);
        fixtures.insertLedgerWithEverything("alice-home", ALICE, "Home");
        fixtures.insertLedgerWithEverything("alice-trip", ALICE, "Trip");
        fixtures.insertLedgerWithEverything("bob-home", BOB, "Home");
    }

    @Test
    void delete_removesEverythingInTheLedger_andNothingElse() throws Exception {
        // The fixture reaches every table, summaries included, or this proves nothing.
        assertThat(fixtures.countRowsOfLedger("alice-home")).allSatisfy((table, rows) ->
                assertThat(rows).as(table).isPositive());
        final var trip = fixtures.countRowsOfLedger("alice-trip");
        final var bobsHome = fixtures.countRowsOfLedger("bob-home");

        mockMvc.perform(delete("/v1/ledgers/home").with(jwtFor(ALICE)))
                .andExpect(status().isNoContent());

        assertThat(fixtures.countRowsOfLedger("alice-home")).allSatisfy((table, rows) ->
                assertThat(rows).as(table).isZero());
        assertThat(ledgerExists("alice-home")).isFalse();
        // Alice's other ledger, and Bob's ledger with the same slug, are untouched.
        assertThat(fixtures.countRowsOfLedger("alice-trip")).isEqualTo(trip);
        assertThat(fixtures.countRowsOfLedger("bob-home")).isEqualTo(bobsHome);
        assertThat(ledgerExists("bob-home")).isTrue();
    }

    @Test
    void delete_unknownSlug_isNotFound() throws Exception {
        mockMvc.perform(delete("/v1/ledgers/nope").with(jwtFor(ALICE)))
                .andExpect(status().isNotFound());
    }

    /** Like every write without a bearer token, CSRF protection turns it away before authentication. */
    @Test
    void delete_withoutToken_isForbidden() throws Exception {
        mockMvc.perform(delete("/v1/ledgers/home"))
                .andExpect(status().isForbidden());

        assertThat(ledgerExists("alice-home")).isTrue();
    }

    private boolean ledgerExists(String id) {
        return jdbcClient.sql("SELECT COUNT(*) FROM ledgers WHERE id = :id").param("id", id)
                .query(Long.class).single() > 0;
    }
}
