package com.rslima.ricash.users;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.rslima.ricash.configuration.IdentityProviderProperties;
import io.micrometer.observation.ObservationRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Manages users through the Auth0 Management API: a client-credentials token
 * for the Management API audience, then {@code DELETE /api/v2/users/{id}}
 * (account deletion), {@code POST /api/v2/users/{id}/identities} (linking a
 * sign-in method) or {@code GET /api/v2/users/{id}} (its identities). These
 * calls are rare, so every one fetches its own token.
 *
 * <p>The user's subject is in the request path, and must reach neither the
 * logs nor the exported traces. This client is therefore built without the
 * shared {@code OutboundRequestLogger} (which logs the raw path) and without
 * observations (a client span exports the full URL), and logs its own line
 * with the path template instead.
 */
@Slf4j
public class Auth0IdentityProviderUsers implements IdentityProviderUsers {

    private static final String TOKEN_PATH = "/oauth/token";
    private static final String USER_PATH = "/api/v2/users/{id}";
    private static final String IDENTITIES_PATH = "/api/v2/users/{id}/identities";

    private final RestClient restClient;
    private final IdentityProviderProperties properties;
    private final String host;

    /** @param restClientBuilder the auto-configured builder (for its timeouts); this client changes it */
    public Auth0IdentityProviderUsers(RestClient.Builder restClientBuilder, IdentityProviderProperties properties) {
        this.restClient = restClientBuilder
                .baseUrl(properties.managementBaseUrl())
                .requestInterceptors(List::clear)
                .observationRegistry(ObservationRegistry.NOOP)
                .build();
        this.properties = properties;
        this.host = URI.create(properties.managementBaseUrl()).getHost();
    }

    @Override
    public void delete(String subject) {
        final var token = accessToken();
        final var start = System.nanoTime();
        try {
            final var response = restClient.delete()
                    .uri(USER_PATH, subject)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    // Already gone: nothing left to delete.
                    .onStatus(status -> status.value() == HttpStatus.NOT_FOUND.value(), (request, reply) -> { })
                    .toBodilessEntity();
            logCall("DELETE", USER_PATH, response.getStatusCode().value(), start);
        } catch (RestClientException e) {
            throw failure("DELETE", USER_PATH, e, start);
        }
        log.info("Deleted the user at the identity provider");
    }

    @Override
    public void link(String subject, String otherSubject) {
        // A subject is "<provider>|<id at that provider>", e.g. "google-oauth2|123", "auth0|abc".
        final int separator = otherSubject.indexOf('|');
        if (separator <= 0 || separator == otherSubject.length() - 1) {
            throw new SignInMethodNotLinkableException();
        }
        final var body = Map.of(
                "provider", otherSubject.substring(0, separator),
                "user_id", otherSubject.substring(separator + 1));
        final var token = accessToken();
        final var start = System.nanoTime();
        try {
            final var response = restClient.post()
                    .uri(IDENTITIES_PATH, subject)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            logCall("POST", IDENTITIES_PATH, response.getStatusCode().value(), start);
        } catch (RestClientResponseException e) {
            final int status = e.getStatusCode().value();
            if (status == HttpStatus.BAD_REQUEST.value() || status == HttpStatus.CONFLICT.value()) {
                // Auth0's refusals: the identity is already linked, or has linked identities of its own.
                logCall("POST", IDENTITIES_PATH, status, start);
                throw new SignInMethodNotLinkableException();
            }
            throw failure("POST", IDENTITIES_PATH, e, start);
        } catch (RestClientException e) {
            throw failure("POST", IDENTITIES_PATH, e, start);
        }
        log.info("Linked a sign-in method at the identity provider");
    }

    @Override
    public List<SignInMethod> signInMethods(String subject) {
        final var token = accessToken();
        final var start = System.nanoTime();
        final UserIdentities user;
        try {
            user = restClient.get()
                    .uri(USER_PATH + "?fields=identities&include_fields=true", subject)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .body(UserIdentities.class);
        } catch (RestClientException e) {
            throw failure("GET", USER_PATH, e, start);
        }
        logCall("GET", USER_PATH, 200, start);
        if (user == null || user.identities() == null) {
            return List.of();
        }
        return user.identities().stream()
                .map(identity -> new SignInMethod(identity.provider(), identity.connection(), identity.social()))
                .toList();
    }

    private String accessToken() {
        final var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", properties.managementClientId());
        form.add("client_secret", properties.managementClientSecret());
        form.add("audience", properties.managementBaseUrl() + "/api/v2/");
        final var start = System.nanoTime();
        final TokenResponse response;
        try {
            response = restClient.post()
                    .uri(TOKEN_PATH)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(TokenResponse.class);
        } catch (RestClientException e) {
            throw failure("POST", TOKEN_PATH, e, start);
        }
        logCall("POST", TOKEN_PATH, 200, start);
        if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
            throw new IdentityProviderException("The identity provider returned no management token");
        }
        return response.accessToken();
    }

    private void logCall(String method, String path, int status, long start) {
        log.info("{} {}{} -> {} in {}ms", method, host, path, status, elapsedMillis(start));
    }

    private IdentityProviderException failure(String method, String path, RestClientException e, long start) {
        final var reason = e instanceof RestClientResponseException response
                ? "status " + response.getStatusCode().value()
                : e.getClass().getSimpleName();
        log.info("{} {}{} failed after {}ms: {}", method, host, path, elapsedMillis(start), reason);
        return new IdentityProviderException("Identity provider " + method + " " + path + " failed: " + reason);
    }

    private static long elapsedMillis(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }

    record TokenResponse(@JsonProperty("access_token") String accessToken) {
    }

    /** The user as {@code GET /api/v2/users/{id}?fields=identities} returns it. */
    record UserIdentities(List<Identity> identities) {
    }

    /** One identity; its {@code user_id} and profile are deliberately not read. */
    record Identity(String provider, String connection, @JsonProperty("isSocial") boolean social) {
    }
}
