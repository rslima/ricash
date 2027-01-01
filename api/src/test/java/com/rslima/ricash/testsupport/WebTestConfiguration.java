package com.rslima.ricash.testsupport;

import com.rslima.ricash.configuration.CorsProperties;
import com.rslima.ricash.configuration.JsonApiLinkConfiguration;
import com.rslima.ricash.configuration.JwtClaimProperties;
import com.rslima.ricash.configuration.JwtRolesConverter;
import com.rslima.ricash.ledgers.DateRanges;
import com.rslima.ricash.web.AuthenticatedUser;
import com.rslima.ricash.web.PagedModels;
import com.rslima.ricash.web.Pages;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/**
 * Security stubs for web-layer tests that don't need a database: a mocked
 * JwtDecoder plus the configuration property records SecurityConfiguration
 * depends on, the helper beans controllers inject and the JSON:API link
 * settings (the @WebMvcTest slice does not pick up plain components or
 * configuration classes). Unlike TestRicashApplication, importing
 * this does NOT start a Postgres container.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({AuthenticatedUser.class, Pages.class, PagedModels.class, DateRanges.class,
        JsonApiLinkConfiguration.class})
public class WebTestConfiguration {

    /** Keycloak's realm-roles claim, as in the dev application.yml. */
    public static final List<String> ROLES_CLAIM = List.of("realm_access", "roles");

    @Bean
    JwtDecoder jwtDecoder() {
        return mock(JwtDecoder.class);
    }

    @Bean
    JwtClaimProperties jwtClaimProperties() {
        return new JwtClaimProperties("", ROLES_CLAIM);
    }

    /** The time web tests run at; controllers that check token ages read it. */
    public static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

    @Bean
    Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    @Bean
    CorsProperties corsProperties() {
        return new CorsProperties(List.of("http://localhost:5173"));
    }

    /**
     * MockMvc post-processor authenticating the request as the given user: the
     * subject is the user id.
     */
    public static SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor jwtFor(String userId) {
        return jwt().jwt(builder -> builder.subject(userId));
    }

    /**
     * As {@link #jwtFor}, for a user holding the identity provider's admin
     * role. The authorities come from the token's roles claim through the
     * same converter SecurityConfiguration uses.
     */
    public static SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor adminJwtFor(String userId) {
        return jwt()
                .jwt(builder -> builder.subject(userId)
                        .claim("realm_access", Map.of("roles", List.of(AuthenticatedUser.ADMIN_ROLE))))
                .authorities(new JwtRolesConverter(ROLES_CLAIM));
    }
}
