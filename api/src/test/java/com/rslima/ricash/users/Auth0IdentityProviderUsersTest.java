package com.rslima.ricash.users;

import com.rslima.ricash.configuration.IdentityProviderProperties;
import com.rslima.ricash.logging.OutboundRequestLogger;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class Auth0IdentityProviderUsersTest {

    private static final String TENANT = "https://tenant.example.com";
    private static final String SUBJECT = "google-oauth2|123";
    private static final String USER_URL = TENANT + "/api/v2/users/google-oauth2%7C123";

    private MockRestServiceServer server;
    private Auth0IdentityProviderUsers users;
    private final List<String> observations = new ArrayList<>();

    @BeforeEach
    void setUp() {
        // Built like the auto-configured builder: the shared outbound logger
        // and an observation registry are already on it.
        final var registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override
            public void onStart(Observation.Context context) {
                observations.add(context.getName());
            }

            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }
        });
        final var builder = RestClient.builder()
                .requestInterceptor(new OutboundRequestLogger())
                .observationRegistry(registry);
        server = MockRestServiceServer.bindTo(builder).build();
        users = new Auth0IdentityProviderUsers(builder,
                new IdentityProviderProperties(TENANT + "/", "client-id", "client-secret"));
    }

    private void expectToken() {
        final var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", "client-id");
        form.add("client_secret", "client-secret");
        form.add("audience", TENANT + "/api/v2/");
        server.expect(requestTo(TENANT + "/oauth/token"))
                .andExpect(method(POST))
                .andExpect(content().formData(form))
                .andRespond(withSuccess("{\"access_token\":\"management-token\",\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON));
    }

    @Test
    void delete_getsAManagementToken_thenDeletesTheUserBySubject(CapturedOutput output) {
        expectToken();
        server.expect(requestTo(USER_URL))
                .andExpect(method(DELETE))
                .andExpect(header("Authorization", "Bearer management-token"))
                .andRespond(withNoContent());

        users.delete(SUBJECT);

        server.verify();
        assertThat(output).contains("DELETE tenant.example.com/api/v2/users/{id} -> 204")
                .contains("Deleted the user at the identity provider");
        assertSubjectNeverRecorded(output);
    }

    @Test
    void delete_alreadyGone_succeeds(CapturedOutput output) {
        expectToken();
        server.expect(requestTo(USER_URL)).andExpect(method(DELETE)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        users.delete(SUBJECT);

        server.verify();
        assertSubjectNeverRecorded(output);
    }

    @Test
    void delete_refused_failsWithTheStatusOnly(CapturedOutput output) {
        expectToken();
        server.expect(requestTo(USER_URL)).andExpect(method(DELETE))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> users.delete(SUBJECT))
                .isInstanceOf(IdentityProviderException.class)
                .hasMessageContaining("status 500")
                .hasNoCause();
        assertSubjectNeverRecorded(output);
    }

    @Test
    void delete_unreachable_failsWithoutTheUrl(CapturedOutput output) {
        expectToken();
        // I/O errors repeat the full URL, subject included.
        server.expect(requestTo(USER_URL)).andExpect(method(DELETE))
                .andRespond(withException(new IOException("connection reset for " + USER_URL)));

        assertThatThrownBy(() -> users.delete(SUBJECT))
                .isInstanceOf(IdentityProviderException.class)
                .hasMessageContaining("ResourceAccessException")
                .hasNoCause()
                .message().doesNotContain("google-oauth2");
        assertSubjectNeverRecorded(output);
    }

    @Test
    void delete_tokenRefused_deletesNothing() {
        server.expect(requestTo(TENANT + "/oauth/token")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> users.delete(SUBJECT))
                .isInstanceOf(IdentityProviderException.class)
                .hasMessageContaining("status 401");
        server.verify();
    }

    // --- Linking and listing sign-in methods ---

    private static final String OTHER_SUBJECT = "auth0|65abcdef";

    @Test
    void link_postsTheOtherIdentitysProviderAndId_toTheUser(CapturedOutput output) {
        expectToken();
        server.expect(requestTo(USER_URL + "/identities"))
                .andExpect(method(POST))
                .andExpect(header("Authorization", "Bearer management-token"))
                .andExpect(content().json("{\"provider\":\"auth0\",\"user_id\":\"65abcdef\"}", true))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("[]"));

        users.link(SUBJECT, OTHER_SUBJECT);

        server.verify();
        assertThat(output).contains("POST tenant.example.com/api/v2/users/{id}/identities -> 201")
                .contains("Linked a sign-in method at the identity provider")
                .doesNotContain("65abcdef");
        assertSubjectNeverRecorded(output);
    }

    @Test
    void link_refusedByAuth0_isNotLinkable() {
        for (var refusal : List.of(HttpStatus.CONFLICT, HttpStatus.BAD_REQUEST)) {
            server.reset();
            expectToken();
            server.expect(requestTo(USER_URL + "/identities")).andExpect(method(POST)).andRespond(withStatus(refusal));

            assertThatThrownBy(() -> users.link(SUBJECT, OTHER_SUBJECT))
                    .isInstanceOf(SignInMethodNotLinkableException.class);
            server.verify();
        }
    }

    @Test
    void link_failing_isAnIdentityProviderFailure(CapturedOutput output) {
        expectToken();
        server.expect(requestTo(USER_URL + "/identities")).andExpect(method(POST))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> users.link(SUBJECT, OTHER_SUBJECT))
                .isInstanceOf(IdentityProviderException.class)
                .hasMessageContaining("status 503")
                .hasNoCause();
        assertSubjectNeverRecorded(output);
    }

    @Test
    void link_otherSubjectWithoutAProvider_isNotLinkable_withoutCallingAuth0() {
        assertThatThrownBy(() -> users.link(SUBJECT, "no-provider"))
                .isInstanceOf(SignInMethodNotLinkableException.class);
        server.verify();
    }

    @Test
    void signInMethods_readsTheUsersIdentities(CapturedOutput output) {
        expectToken();
        server.expect(requestTo(USER_URL + "?fields=identities&include_fields=true"))
                .andExpect(method(GET))
                .andExpect(header("Authorization", "Bearer management-token"))
                .andRespond(withSuccess("""
                        {"identities": [
                          {"provider": "google-oauth2", "user_id": "123", "connection": "google-oauth2",
                           "isSocial": true, "profileData": {"email": "someone@example.com"}},
                          {"provider": "auth0", "user_id": "65abcdef", "connection": "Username-Password-Authentication",
                           "isSocial": false}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(users.signInMethods(SUBJECT)).containsExactly(
                new SignInMethod("google-oauth2", "google-oauth2", true),
                new SignInMethod("auth0", "Username-Password-Authentication", false));

        server.verify();
        assertThat(output).contains("GET tenant.example.com/api/v2/users/{id} -> 200");
        assertSubjectNeverRecorded(output);
    }

    private void assertSubjectNeverRecorded(CapturedOutput output) {
        assertThat(output).doesNotContain("google-oauth2");
        assertThat(observations).isEmpty();
    }
}
