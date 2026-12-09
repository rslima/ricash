package com.rslima.ricash.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "ricash.security.jwt")
/**
 * @param principalClaimName JWT claim used as the application user id
 * @param audience required {@code aud} value; blank disables the check (dev)
 * @param rolesClaim path to the access token's array of role names, one claim
 *        name per level (see {@link JwtRolesConverter}); empty grants no roles
 */
public record JwtClaimProperties(
        String principalClaimName,
        String audience,
        List<String> rolesClaim
) {
}
