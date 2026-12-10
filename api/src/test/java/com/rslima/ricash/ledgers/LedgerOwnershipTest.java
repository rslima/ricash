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

/** A ledger's slug is only unique per user: another user's slug never reaches their ledger. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class LedgerOwnershipTest {

    private static final String VICTIM = "auth0|victim";
    private static final String ATTACKER = "auth0|attacker";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    private DbFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(VICTIM);
        fixtures.insertUser(ATTACKER);
        fixtures.insertLedgerWithEverything("victim-savings", VICTIM, "Savings");
    }

    @Test
    void otherUser_cannotDeleteForeignLedger() throws Exception {
        final var before = fixtures.countRowsOfLedger("victim-savings");

        mockMvc.perform(delete("/v1/ledgers/savings").with(jwtFor(ATTACKER)))
                .andExpect(status().isNotFound());

        assertThat(fixtures.countRowsOfLedger("victim-savings")).isEqualTo(before);
    }

    @Test
    void otherUser_withTheSameSlug_deletesOnlyTheirOwn() throws Exception {
        fixtures.insertLedger("attacker-savings", ATTACKER, "Savings", "BRL");
        final var before = fixtures.countRowsOfLedger("victim-savings");

        mockMvc.perform(delete("/v1/ledgers/savings").with(jwtFor(ATTACKER)))
                .andExpect(status().isNoContent());

        assertThat(fixtures.countRowsOfLedger("victim-savings")).isEqualTo(before);
        assertThat(jdbcClient.sql("SELECT id FROM ledgers").query(String.class).list())
                .containsExactly("victim-savings");
    }
}
