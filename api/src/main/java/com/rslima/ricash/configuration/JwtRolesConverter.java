package com.rslima.ricash.configuration;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Grants {@code ROLE_<name>} for each role name the identity provider put in
 * the access token. The roles sit at a different place per provider, so the
 * claim is a path, one claim name per level: Keycloak nests realm roles under
 * {@code realm_access.roles}, while the Auth0 post-login action
 * ({@code infra/auth0.tf}) sets a flat, namespaced {@code https://ricash.app/roles}
 * claim whose own name contains dots. A missing claim, or anything along the
 * path that is not the expected object or array, grants nothing.
 *
 * <p>Created by {@link SecurityConfiguration}, deliberately not a bean.
 */
public class JwtRolesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private final List<String> claimPath;

    public JwtRolesConverter(List<String> claimPath) {
        this.claimPath = claimPath == null ? List.of() : List.copyOf(claimPath);
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        if (claimPath.isEmpty()) {
            return List.of();
        }
        Object value = jwt.getClaims();
        for (String name : claimPath) {
            if (!(value instanceof Map<?, ?> claims)) {
                return List.of();
            }
            value = claims.get(name);
        }
        if (!(value instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(role -> !role.isBlank())
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }
}
