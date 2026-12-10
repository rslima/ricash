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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Not {@code @Transactional}, so the deletion's own transaction rolls back for
 * real: when the identity provider fails, the user keeps their data and can
 * retry, rather than keep a sign-in with no data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
class UserDeletionRollbackTest {

    private static final String ALICE = "auth0|alice";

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
        fixtures.insertLedgerWithEverything("alice-home", ALICE, "Home");
        fixtures.insertManualExchangeRate("alice-rate", ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 14));
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanAll();
    }

    @Test
    void deleteMe_identityProviderFails_keepsAllTheData() throws Exception {
        final var before = fixtures.countRowsOfLedger("alice-home");
        doThrow(new IdentityProviderException("Identity provider DELETE failed: status 503"))
                .when(identityProviderUsers).delete(anyString());

        mockMvc.perform(delete("/v1/me").with(jwtFor(ALICE)))
                .andExpect(status().isInternalServerError());

        assertThat(fixtures.countRowsOfLedger("alice-home")).isEqualTo(before);
        assertThat(jdbcClient.sql("SELECT id FROM users").query(String.class).list()).containsExactly(ALICE);
        assertThat(jdbcClient.sql("SELECT id FROM exchange_rates").query(String.class).list())
                .containsExactly("alice-rate");
    }
}
