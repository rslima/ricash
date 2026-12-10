package com.rslima.ricash.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A wrong roles-claim path fails closed and silently (nobody is an admin), so
 * pin each environment's path against the claim its identity provider sets.
 */
class JwtClaimPropertiesBindingTest {

    @Test
    void dev_readsKeycloakRealmRoles() throws IOException {
        assertThat(bind("application.yml").rolesClaim()).containsExactly("realm_access", "roles");
    }

    @Test
    void prod_readsTheAuth0ActionClaim_asOneName() throws IOException {
        // The namespace the post-login action in infra/auth0.tf writes.
        assertThat(bind("application-prod.yml").rolesClaim()).containsExactly("https://ricash.app/roles");
    }

    @Test
    void bothEnvironments_linkPreV17UsersByPreferredUsername() throws IOException {
        // The claim the API keyed users by before V17, which the Auth0 action
        // and Keycloak both set; a wrong name would strand those users.
        assertThat(bind("application.yml").legacyUserClaim()).isEqualTo("preferred_username");
        assertThat(bind("application-prod.yml").legacyUserClaim()).isEqualTo("preferred_username");
    }

    private static JwtClaimProperties bind(String file) throws IOException {
        final var sources = new YamlPropertySourceLoader().load(file, new ClassPathResource(file));
        return new Binder(ConfigurationPropertySources.from(sources))
                .bind("ricash.security.jwt", JwtClaimProperties.class)
                .orElseThrow(() -> new AssertionError("ricash.security.jwt not bound from " + file));
    }
}
