package com.rslima.ricash.users;

import com.rslima.ricash.TestRicashApplication;
import com.rslima.ricash.testsupport.DbFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class UserDeletionTest {

    private static final String ALICE = "auth0|alice";
    private static final String BOB = "auth0|bob";

    /** Tables that are not a ledger's: the users, their ledgers, exchange rates, Flyway's own. */
    private static final Set<String> TABLES_OUTSIDE_LEDGERS =
            Set.of("users", "ledgers", "exchange_rates", "flyway_schema_history");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private IdentityProviderUsers identityProviderUsers;

    private DbFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(ALICE);
        fixtures.insertUser(BOB);
        fixtures.insertLedgerWithEverything("alice-home", ALICE, "Home");
        fixtures.insertLedgerWithEverything("alice-trip", ALICE, "Trip");
        // A reference between two of her own ledgers does not stop her account going.
        fixtures.insertTransaction("trip-tx", "alice-trip", "Cross-ledger", LocalDate.of(2026, 7, 20));
        fixtures.insertEntry("trip-tx", "alice-home-checking", "5.00", "DEBIT", "BRL");
        fixtures.insertManualExchangeRate("alice-rate", ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 14));
        fixtures.insertLedgerWithEverything("bob-home", BOB, "Home");
        fixtures.insertManualExchangeRate("bob-rate", BOB, "USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        fixtures.insertProviderExchangeRate("provider-rate", "USD", "BRL", "5.65", LocalDate.of(2026, 7, 14));
    }

    @Test
    void deleteMe_removesEverythingOfTheUser_thenTheirSignIn() throws Exception {
        final var bobsHome = fixtures.countRowsOfLedger("bob-home");

        mockMvc.perform(delete("/v1/me").with(jwtFor(ALICE)))
                .andExpect(status().isNoContent());

        assertThat(fixtures.countRowsOfLedger("alice-home")).allSatisfy((table, rows) ->
                assertThat(rows).as(table).isZero());
        assertThat(fixtures.countRowsOfLedger("alice-trip")).allSatisfy((table, rows) ->
                assertThat(rows).as(table).isZero());
        assertThat(ids("SELECT id FROM ledgers")).containsExactly("bob-home");
        assertThat(ids("SELECT id FROM users")).containsExactly(BOB);
        // Her manual rate went with her; shared market data and Bob's rate stay.
        assertThat(ids("SELECT id FROM exchange_rates")).containsExactlyInAnyOrder("bob-rate", "provider-rate");
        assertThat(fixtures.countRowsOfLedger("bob-home")).isEqualTo(bobsHome);
        verify(identityProviderUsers).delete(ALICE);
    }

    @Test
    void deleteMe_userWithNoData_stillDeletesTheirSignIn() throws Exception {
        mockMvc.perform(delete("/v1/me").with(jwtFor("auth0|carol")))
                .andExpect(status().isNoContent());

        verify(identityProviderUsers).delete("auth0|carol");
        assertThat(ids("SELECT id FROM users")).containsExactlyInAnyOrder(ALICE, BOB);
    }

    /** Like every write without a bearer token, CSRF protection turns it away before authentication. */
    @Test
    void deleteMe_withoutToken_isForbidden() throws Exception {
        mockMvc.perform(delete("/v1/me")).andExpect(status().isForbidden());

        assertThat(ids("SELECT id FROM users")).containsExactlyInAnyOrder(ALICE, BOB);
        verifyNoInteractions(identityProviderUsers);
    }

    @Test
    void everyTable_isCoveredByTheDeletionTests() {
        final var tables = new HashSet<>(ids("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'"""));
        final var covered = new HashSet<>(fixtures.countRowsOfLedger("alice-home").keySet());
        covered.addAll(TABLES_OUTSIDE_LEDGERS);

        assertThat(tables)
                .as("A new table: make ledger and user deletion remove its rows (LedgerJdbcRepository.deleteAll,"
                        + " users/delete.sql), seed it in DbFixtures.insertLedgerWithEverything and"
                        + " countRowsOfLedger, then list it there or in TABLES_OUTSIDE_LEDGERS")
                .isEqualTo(covered);
    }

    private List<String> ids(String sql) {
        return jdbcClient.sql(sql).query(String.class).list();
    }
}
