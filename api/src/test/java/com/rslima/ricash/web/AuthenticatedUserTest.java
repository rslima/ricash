package com.rslima.ricash.web;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.AuthorityUtils;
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

    @Test
    void isAdmin_onlyWithTheAdminRole() {
        assertThat(authenticatedUser.isAdmin(token("boss", "ROLE_admin", "ROLE_offline_access"))).isTrue();
        assertThat(authenticatedUser.isAdmin(token("someone", "ROLE_offline_access"))).isFalse();
        assertThat(authenticatedUser.isAdmin(token("someone"))).isFalse();
        // A scope or a differently cased role is not the role.
        assertThat(authenticatedUser.isAdmin(token("someone", "SCOPE_admin", "ROLE_ADMIN"))).isFalse();
    }

    private static JwtAuthenticationToken token(String userId, String... authorities) {
        final var jwt = new Jwt("t", Instant.EPOCH, Instant.MAX, Map.of("alg", "none"), Map.of("sub", userId));
        return new JwtAuthenticationToken(jwt, AuthorityUtils.createAuthorityList(authorities), userId);
    }
}
