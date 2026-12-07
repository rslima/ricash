package com.rslima.ricash.web;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuthenticatedUserTest {

    private final AuthenticatedUser authenticatedUser = new AuthenticatedUser();

    @Test
    void userId_isThePrincipalName() {
        assertThat(authenticatedUser.userId(token("someone@example.com"))).isEqualTo("someone@example.com");
    }

    @Test
    void logId_isAShortStablePseudonym() {
        final var logId = authenticatedUser.logId(token("someone@example.com"));

        assertThat(logId).matches("[0-9a-f]{8}");
        assertThat(authenticatedUser.logId(token("someone@example.com"))).isEqualTo(logId);
        assertThat(authenticatedUser.logId(token("someone-else@example.com"))).isNotEqualTo(logId);
    }

    private static JwtAuthenticationToken token(String userId) {
        final var jwt = new Jwt("t", Instant.EPOCH, Instant.MAX, Map.of("alg", "none"), Map.of("sub", userId));
        return new JwtAuthenticationToken(jwt, null, userId);
    }
}
