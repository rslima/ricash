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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Users created before V17 are keyed by their preferred_username (usually the
 * email). Their first request with a token moves them, their ledgers and their
 * manual exchange rates to the token's subject.
 *
 * <p>The linker remembers subjects per process, so every test uses subjects of
 * its own.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class LegacyUserLinkTest {

    private static final String EMAIL = "alice@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    private DbFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(EMAIL);
        fixtures.insertLedger("ledger-alice", EMAIL, "Main", "BRL");
        fixtures.insertManualExchangeRate("rate-alice", EMAIL, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 14));
    }

    private static String subject(String provider) {
        return provider + "|" + UUID.randomUUID();
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String subject,
                                                    String preferredUsername) {
        return request.with(jwt().jwt(token -> token.subject(subject).claim("preferred_username", preferredUsername)))
                .accept(JSON_API_VALUE);
    }

    @Test
    void firstRequest_movesTheUserAndTheirDataToTheSubject() throws Exception {
        var sub = subject("auth0");

        mockMvc.perform(as(get("/v1/ledgers"), sub, EMAIL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id", is("ledger-alice")));

        assertThat(jdbcClient.sql("SELECT id FROM users").query(String.class).list()).containsExactly(sub);
        assertThat(jdbcClient.sql("SELECT user_id FROM ledgers WHERE id = 'ledger-alice'")
                .query(String.class).single()).isEqualTo(sub);
        assertThat(jdbcClient.sql("SELECT user_id FROM exchange_rates WHERE id = 'rate-alice'")
                .query(String.class).single()).isEqualTo(sub);

        // Later requests find everything under the subject.
        mockMvc.perform(as(get("/v1/exchange-rates"), sub, EMAIL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id", is("rate-alice")));
    }

    @Test
    void anotherSignInMethodWithTheSameEmail_isASeparateAccount() throws Exception {
        var google = subject("google-oauth2");
        var password = subject("auth0");
        mockMvc.perform(as(get("/v1/ledgers"), google, EMAIL))
                .andExpect(jsonPath("$.data", hasSize(1)));

        // The first identity took the data; the second one starts empty.
        mockMvc.perform(as(get("/v1/ledgers"), password, EMAIL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        assertThat(jdbcClient.sql("SELECT user_id FROM ledgers WHERE id = 'ledger-alice'")
                .query(String.class).single()).isEqualTo(google);
    }

    @Test
    void newUser_isKeyedByTheSubjectFromTheStart() throws Exception {
        var sub = subject("auth0");

        mockMvc.perform(as(post("/v1/ledgers"), sub, "bob@example.com")
                        .contentType("application/json")
                        .content("{\"name\":\"Bob's\",\"currency\":\"EUR\"}"))
                .andExpect(status().isCreated());

        assertThat(jdbcClient.sql("SELECT id FROM users ORDER BY id").query(String.class).list())
                .containsExactlyInAnyOrder(EMAIL, sub);
        assertThat(jdbcClient.sql("SELECT COUNT(*) FROM ledgers WHERE user_id = :sub")
                .param("sub", sub).query(Long.class).single()).isEqualTo(1);
        // Alice's account is untouched.
        assertThat(jdbcClient.sql("SELECT user_id FROM ledgers WHERE id = 'ledger-alice'")
                .query(String.class).single()).isEqualTo(EMAIL);
    }
}
