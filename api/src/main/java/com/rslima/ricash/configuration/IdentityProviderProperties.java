package com.rslima.ricash.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The identity provider's management API, used to delete a user's sign-in
 * identity when they delete their account. Blank in development and tests
 * (Keycloak): the identity is then kept. application-prod.yml binds all three
 * to environment variables without defaults, so production refuses to start
 * without them rather than silently keep identities.
 *
 * @param managementBaseUrl    the Auth0 tenant ({@code https://tenant.auth0.com}),
 *                             the issuer URI in production
 * @param managementClientId   a machine-to-machine client granted only
 *                             {@code delete:users} on the Management API
 * @param managementClientSecret that client's secret
 */
@ConfigurationProperties("ricash.identity-provider")
public record IdentityProviderProperties(String managementBaseUrl, String managementClientId,
                                         String managementClientSecret) {

    public IdentityProviderProperties {
        managementBaseUrl = resolved("management-base-url", managementBaseUrl).replaceAll("/+$", "");
        managementClientId = resolved("management-client-id", managementClientId);
        managementClientSecret = resolved("management-client-secret", managementClientSecret);
    }

    /**
     * Binding can keep an unset {@code ${VARIABLE}} as literal text instead of
     * failing; this makes it fail, so production cannot start half configured.
     */
    private static String resolved(String property, String value) {
        if (value == null) {
            return "";
        }
        if (value.contains("${")) {
            throw new IllegalArgumentException(
                    "ricash.identity-provider." + property + " is unset: " + value + " did not resolve");
        }
        return value;
    }

    public boolean managementConfigured() {
        return !managementClientId.isBlank();
    }
}
