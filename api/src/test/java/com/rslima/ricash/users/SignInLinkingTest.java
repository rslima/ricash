package com.rslima.ricash.users;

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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Linking a second sign-in method brings that sign-in's data into the
 * caller's account, all or nothing. Not {@code @Transactional}, so a failing
 * identity provider rolls the move back for real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
class SignInLinkingTest {

    private static final String ALICE = "auth0|alice";
    private static final String ALICE_GOOGLE = "google-oauth2|alice";
    private static final String ALICE_OLD_ID = "alice@example.com";
    private static final String OTHER_TOKEN = "alice-google-token";
    private static final LocalDate DAY = LocalDate.of(2026, 7, 14);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private JwtDecoder jwtDecoder;

    @MockitoSpyBean
    private IdentityProviderUsers identityProviderUsers;

    private DbFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(ALICE);
        fixtures.insertLedger("alice-main", ALICE, "Main", "BRL");
        fixtures.insertManualExchangeRate("alice-usd", ALICE, "USD", "BRL", "5.60", DAY);

        fixtures.insertUser(ALICE_GOOGLE);
        fixtures.insertLedgerWithEverything("google-main", ALICE_GOOGLE, "Main");
        fixtures.insertLedger("google-travel", ALICE_GOOGLE, "Travel", "EUR");
        fixtures.insertManualExchangeRate("google-usd", ALICE_GOOGLE, "USD", "BRL", "5.70", DAY);
        fixtures.insertManualExchangeRate("google-eur", ALICE_GOOGLE, "EUR", "BRL", "6.10", DAY);

        doReturn(Jwt.withTokenValue(OTHER_TOKEN)
                .header("alg", "none")
                .subject(ALICE_GOOGLE)
                .issuedAt(Instant.now())
                .claim("preferred_username", ALICE_OLD_ID)
                .build()).when(jwtDecoder).decode(OTHER_TOKEN);
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanAll();
    }

    private ResultActions linkGoogle() throws Exception {
        return mockMvc.perform(post("/v1/me/sign-in-methods")
                .with(jwtFor(ALICE))
                .contentType("application/json")
                .content("{\"accessToken\":\"" + OTHER_TOKEN + "\"}"));
    }

    private List<org.assertj.core.groups.Tuple> ledgers() {
        return jdbcClient.sql("SELECT id, user_id, slug, name FROM ledgers ORDER BY id")
                .query((rs, n) -> tuple(rs.getString("id"), rs.getString("user_id"), rs.getString("slug"),
                        rs.getString("name")))
                .list();
    }

    private List<org.assertj.core.groups.Tuple> manualRates() {
        return jdbcClient.sql("SELECT id, user_id FROM exchange_rates WHERE user_id IS NOT NULL ORDER BY id")
                .query((rs, n) -> tuple(rs.getString("id"), rs.getString("user_id")))
                .list();
    }

    @Test
    void link_movesTheOtherSignInsLedgersAndRates_thenLinksAtTheIdentityProvider() throws Exception {
        final Map<String, Long> before = fixtures.countRowsOfLedger("google-main");

        linkGoogle().andExpect(status().isNoContent());

        assertThat(ledgers()).containsExactly(
                tuple("alice-main", ALICE, "main", "Main"),
                tuple("google-main", ALICE, "main-1", "Main"),
                tuple("google-travel", ALICE, "travel", "Travel"));
        assertThat(fixtures.countRowsOfLedger("google-main")).isEqualTo(before);
        // Alice already had a USD rate that day: hers stays.
        assertThat(manualRates()).containsExactly(
                tuple("alice-usd", ALICE),
                tuple("google-eur", ALICE));
        assertThat(jdbcClient.sql("SELECT id FROM users").query(String.class).list()).containsExactly(ALICE);
        verify(identityProviderUsers).link(ALICE, ALICE_GOOGLE);
    }

    @Test
    void link_leavesNoRowOfTheOtherUserInAnyTableReferencingUsers() throws Exception {
        linkGoogle().andExpect(status().isNoContent());

        final var columns = jdbcClient.sql("""
                        SELECT c.conrelid::regclass::text AS tbl, a.attname AS col
                        FROM pg_constraint c
                        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
                        WHERE c.contype = 'f' AND c.confrelid = 'public.users'::regclass
                        """)
                .query((rs, n) -> rs.getString("tbl") + "." + rs.getString("col"))
                .list();
        assertThat(columns).isNotEmpty();
        for (var column : columns) {
            final var parts = column.split("\\.");
            assertThat(jdbcClient.sql("SELECT COUNT(*) FROM " + parts[0] + " WHERE " + parts[1] + " = :userId")
                    .param("userId", ALICE_GOOGLE).query(Long.class).single())
                    .as(column).isZero();
        }
    }

    @Test
    void link_bringsAlongAPreV17UserStoredUnderTheOtherSignInsUsername() throws Exception {
        fixtures.insertUser(ALICE_OLD_ID);
        fixtures.insertLedger("old-savings", ALICE_OLD_ID, "Savings", "BRL");
        fixtures.insertManualExchangeRate("old-gbp", ALICE_OLD_ID, "GBP", "BRL", "7.20", DAY);

        linkGoogle().andExpect(status().isNoContent());

        assertThat(ledgers()).contains(tuple("old-savings", ALICE, "savings", "Savings"));
        assertThat(manualRates()).contains(tuple("old-gbp", ALICE));
        assertThat(jdbcClient.sql("SELECT id FROM users").query(String.class).list()).containsExactly(ALICE);
    }

    @Test
    void link_identityProviderRefuses_movesNothing() throws Exception {
        final var ledgersBefore = ledgers();
        final var ratesBefore = manualRates();
        doThrow(new SignInMethodNotLinkableException()).when(identityProviderUsers).link(anyString(), anyString());

        linkGoogle().andExpect(status().isConflict());

        assertThat(ledgers()).isEqualTo(ledgersBefore);
        assertThat(manualRates()).isEqualTo(ratesBefore);
        assertThat(jdbcClient.sql("SELECT id FROM users ORDER BY id").query(String.class).list())
                .containsExactly(ALICE, ALICE_GOOGLE);
    }

    @Test
    void link_theSignInTheCallerUses_is400() throws Exception {
        doReturn(Jwt.withTokenValue("own-token")
                .header("alg", "none").subject(ALICE).issuedAt(Instant.now()).build())
                .when(jwtDecoder).decode("own-token");

        mockMvc.perform(post("/v1/me/sign-in-methods")
                        .with(jwtFor(ALICE))
                        .contentType("application/json")
                        .content("{\"accessToken\":\"own-token\"}"))
                .andExpect(status().isBadRequest());
    }
}
