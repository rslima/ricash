package com.rslima.ricash.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Binds the identity-provider properties as the application does, placeholders included. */
class IdentityProviderPropertiesBindingTest {

    @Test
    void dev_hasNoManagementClient() throws IOException {
        assertThat(bind("application.yml", Map.of()).managementConfigured()).isFalse();
    }

    @Test
    void prod_readsTheClientFromTheEnvironment() throws IOException {
        final var properties = bind("application-prod.yml", Map.of(
                "AUTH0_ISSUER_URI", "https://tenant.us.auth0.com/",
                "AUTH0_MANAGEMENT_CLIENT_ID", "client-id",
                "AUTH0_MANAGEMENT_CLIENT_SECRET", "client-secret"));

        assertThat(properties.managementConfigured()).isTrue();
        // The issuer's trailing slash is dropped, so paths join cleanly.
        assertThat(properties.managementBaseUrl()).isEqualTo("https://tenant.us.auth0.com");
        assertThat(properties.managementClientId()).isEqualTo("client-id");
        assertThat(properties.managementClientSecret()).isEqualTo("client-secret");
    }

    @Test
    void prod_refusesToBindWithoutTheClient() {
        // A missing terraform apply must fail the deploy, not keep identities.
        assertThatThrownBy(() -> bind("application-prod.yml", Map.of("AUTH0_ISSUER_URI", "https://tenant.us.auth0.com/")))
                .rootCause()
                .hasMessageContaining("AUTH0_MANAGEMENT_CLIENT_ID");
    }

    private static IdentityProviderProperties bind(String file, Map<String, Object> variables) throws IOException {
        final var environment = new MockEnvironment();
        variables.forEach((name, value) -> environment.setProperty(name, value.toString()));
        new YamlPropertySourceLoader().load(file, new ClassPathResource(file))
                .forEach(source -> environment.getPropertySources().addLast(source));
        return Binder.get(environment)
                .bind("ricash.identity-provider", IdentityProviderProperties.class)
                .orElseThrow(() -> new AssertionError("ricash.identity-provider not bound from " + file));
    }
}
