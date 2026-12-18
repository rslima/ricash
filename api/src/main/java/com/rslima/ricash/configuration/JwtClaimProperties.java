package com.rslima.ricash.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "ricash.security.jwt")
/**
 * The application user id is always the token's subject ({@code sub}).
 *
 * @param audience required {@code aud} value; blank disables the check (dev)
 * @param rolesClaim path to the access token's array of role names, one claim
 *        name per level (see {@link JwtRolesConverter}); empty grants no roles
 */
public record JwtClaimProperties(
        String audience,
        List<String> rolesClaim
) {
}
