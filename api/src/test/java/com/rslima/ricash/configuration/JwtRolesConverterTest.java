package com.rslima.ricash.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JwtRolesConverterTest {

    private static final List<String> KEYCLOAK = List.of("realm_access", "roles");
    private static final List<String> AUTH0 = List.of("https://ricash.app/roles");

    @Test
    void keycloakRealmRoles_becomeRoleAuthorities() {
        final var jwt = jwt(Map.of("realm_access", Map.of("roles", List.of("admin", "offline_access"))));

        assertThat(names(new JwtRolesConverter(KEYCLOAK).convert(jwt)))
                .containsExactly("ROLE_admin", "ROLE_offline_access");
    }

    @Test
    void auth0NamespacedClaim_isOneClaimName_notADottedPath() {
        final var jwt = jwt(Map.of("https://ricash.app/roles", List.of("admin")));

        assertThat(names(new JwtRolesConverter(AUTH0).convert(jwt))).containsExactly("ROLE_admin");
    }

    @Test
    void missingClaim_grantsNothing() {
        assertThat(new JwtRolesConverter(KEYCLOAK).convert(jwt(Map.of("realm_access", Map.of())))).isEmpty();
        assertThat(new JwtRolesConverter(AUTH0).convert(jwt(Map.of()))).isEmpty();
    }

    @Test
    void unexpectedShapes_grantNothing() {
        // An array where an object is expected, a string where the array is expected.
        assertThat(new JwtRolesConverter(KEYCLOAK).convert(jwt(Map.of("realm_access", List.of("admin"))))).isEmpty();
        assertThat(new JwtRolesConverter(AUTH0).convert(jwt(Map.of("https://ricash.app/roles", "admin")))).isEmpty();
    }

    @Test
    void nonStringAndBlankEntries_areSkipped() {
        final var jwt = jwt(Map.of("https://ricash.app/roles", List.of(1, "", " ", "admin")));

        assertThat(names(new JwtRolesConverter(AUTH0).convert(jwt))).containsExactly("ROLE_admin");
    }

    @Test
    void noClaimConfigured_grantsNothing() {
        final var jwt = jwt(Map.of("realm_access", Map.of("roles", List.of("admin"))));

        assertThat(new JwtRolesConverter(List.of()).convert(jwt)).isEmpty();
        assertThat(new JwtRolesConverter(null).convert(jwt)).isEmpty();
    }

    private static Jwt jwt(Map<String, Object> claims) {
        return new Jwt("t", Instant.EPOCH, Instant.MAX, Map.of("alg", "none"),
                claims.isEmpty() ? Map.of("sub", "someone") : claims);
    }

    private static List<String> names(Collection<GrantedAuthority> authorities) {
        return authorities.stream().map(GrantedAuthority::getAuthority).toList();
    }
}
