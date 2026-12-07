package com.rslima.ricash.logging;

import com.rslima.ricash.configuration.SecurityConfiguration;
import com.rslima.ricash.ledgers.LedgerNotFoundException;
import com.rslima.ricash.ledgers.accounts.AccountController;
import com.rslima.ricash.ledgers.accounts.AccountMapperImpl;
import com.rslima.ricash.ledgers.accounts.AccountService;
import com.rslima.ricash.testsupport.WebTestConfiguration;
import com.rslima.ricash.web.AuthenticatedUser;
import com.toedter.spring.hateoas.jsonapi.JsonApiMediaTypeConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Map;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The request id, user pseudonym and error lines, end to end through the web layer. */
@WebMvcTest(controllers = AccountController.class)
@ImportAutoConfiguration(JsonApiMediaTypeConfiguration.class)
@Import({WebTestConfiguration.class, SecurityConfiguration.class, AccountMapperImpl.class})
@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingWebTest {

    /** Shaped like a real prod user id: the Auth0 action falls back to the email. */
    private static final String USER = "someone@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthenticatedUser authenticatedUser;

    @MockitoBean
    private AccountService accountService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void errorDocuments_carryTheRequestIdAsTheErrorId(CapturedOutput output) throws Exception {
        when(accountService.listLedgerAccounts(eq(USER), eq("ghost"), any()))
                .thenThrow(new LedgerNotFoundException("ghost"));

        mockMvc.perform(get("/v1/ledgers/ghost/accounts").accept(JSON_API_VALUE)
                        .header(RequestLogFilter.HEADER, "bug-report-42")
                        .with(jwtFor(USER)))
                .andExpect(status().isNotFound())
                .andExpect(header().string(RequestLogFilter.HEADER, "bug-report-42"))
                .andExpect(jsonPath("$.errors[0].id", is("bug-report-42")));

        assertThat(output).contains("404 Not Found: Ledger not found: ghost");
        assertThat(output).containsPattern("GET /v1/ledgers/ghost/accounts 404 \\d+ms");
    }

    @Test
    void logLinesName_aPseudonym_neverTheUserId(CapturedOutput output) throws Exception {
        when(accountService.listLedgerAccounts(eq(USER), eq("ghost"), any()))
                .thenThrow(new LedgerNotFoundException("ghost"));

        mockMvc.perform(get("/v1/ledgers/ghost/accounts").accept(JSON_API_VALUE).with(jwtFor(USER)))
                .andExpect(status().isNotFound());

        assertThat(output).contains(UserLogFilter.USER + "=" + authenticatedUser.logId(token(USER)));
        assertThat(output).doesNotContain(USER);
    }

    /** IllegalArgumentException details can quote account names and amounts. */
    @Test
    void illegalArgument_logsWhereItWasThrown_notItsMessage(CapturedOutput output) throws Exception {
        when(accountService.listLedgerAccounts(eq(USER), eq("main"), any()))
                .thenThrow(new IllegalArgumentException("debits (1234.56) must equal credits (1200.00) for Nubank Joint"));

        mockMvc.perform(get("/v1/ledgers/main/accounts").accept(JSON_API_VALUE).with(jwtFor(USER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].detail",
                        is("debits (1234.56) must equal credits (1200.00) for Nubank Joint")));

        // Class.method:line of the first application frame (here, the controller calling the mock).
        assertThat(output).containsPattern("400 Bad Request: IllegalArgumentException at AccountController\\.\\w+:\\d+");
        assertThat(output).doesNotContain("1234.56").doesNotContain("Nubank Joint");
    }

    @Test
    void missingToken_logsWhyTheRequestWasRejected(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/v1/ledgers/main/accounts").accept(JSON_API_VALUE))
                .andExpect(status().isUnauthorized());

        assertThat(output).contains("401 Unauthorized: Full authentication is required");
        assertThat(output).containsPattern("GET /v1/ledgers/main/accounts 401 \\d+ms");
    }

    @Test
    void rejectedToken_logsTheFailedCheck_neverTheToken(CapturedOutput output) throws Exception {
        when(jwtDecoder.decode("header.payload.signature"))
                .thenThrow(new BadJwtException("Jwt expired at 2026-12-01T00:00:00Z"));

        mockMvc.perform(get("/v1/ledgers/main/accounts").accept(JSON_API_VALUE)
                        .header("Authorization", "Bearer header.payload.signature"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"));

        assertThat(output).contains("401 Unauthorized: ").contains("Jwt expired at 2026-12-01T00:00:00Z");
        assertThat(output).doesNotContain("header.payload.signature");
    }

    private static JwtAuthenticationToken token(String userId) {
        final var jwt = new Jwt("t", Instant.EPOCH, Instant.MAX, Map.of("alg", "none"), Map.of("sub", userId));
        return new JwtAuthenticationToken(jwt, null, userId);
    }
}
