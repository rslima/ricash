package com.rslima.ricash.configuration;

import com.rslima.ricash.logging.RequestLogFilter;
import com.rslima.ricash.logging.UserLogFilter;
import com.rslima.ricash.web.AuthenticatedUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Collection;
import java.util.List;

import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.security.config.http.SessionCreationPolicy.STATELESS;

@EnableWebSecurity
@Configuration
@Slf4j
public class SecurityConfiguration {

    private final JwtClaimProperties jwtClaimProperties;
    private final CorsProperties corsProperties;

    public SecurityConfiguration(JwtClaimProperties jwtClaimProperties, CorsProperties corsProperties) {
        this.jwtClaimProperties = jwtClaimProperties;
        this.corsProperties = corsProperties;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AuthenticatedUser authenticatedUser)
            throws Exception {
        return http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .authorizeHttpRequests(authorizeRequests ->
                        authorizeRequests
                                .requestMatchers(GET, "/index.html").permitAll()
                                .requestMatchers(GET, "/actuator/health",
                                        "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                                // On-demand provider fetches write shared market data and
                                // spend the shared EODHD quota: admins only. The daily
                                // sweeps, and a conversion with no stored rate, still fetch
                                // on their own.
                                .requestMatchers(POST, "/v1/exchange-rates/fetch",
                                        "/v1/exchange-rates/refetch",
                                        "/v1/ledgers/*/instrument-prices/fetch")
                                .hasRole(AuthenticatedUser.ADMIN_ROLE)
                                .anyRequest().authenticated())
                .oauth2ResourceServer(rs -> rs
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter()))
                        .authenticationEntryPoint(authenticationEntryPoint()))
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(authenticationEntryPoint()))
                .addFilterAfter(new UserLogFilter(authenticatedUser), BearerTokenAuthenticationFilter.class)
                .sessionManagement(session -> session.sessionCreationPolicy(STATELESS))
                .build();
    }

    /**
     * The resource server's own 401 (with its WWW-Authenticate header), plus
     * one log line saying why: a missing, expired or malformed token, or one
     * failing the issuer/audience checks. Spring Security only logs that at
     * DEBUG, so a misconfigured Auth0 audience would otherwise be invisible.
     * The message names the failed check, never the token.
     */
    @Bean
    public AuthenticationEntryPoint authenticationEntryPoint() {
        final var bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();
        return (request, response, exception) -> {
            log.info("401 Unauthorized: {}", exception.getMessage());
            bearerEntryPoint.commence(request, response, exception);
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(corsProperties.allowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        // Neither header is CORS-safelisted; without exposing them,
        // cross-origin clients (Capacitor apps, non-proxied web origins) cannot
        // read the export download's server-generated filename or the request
        // id to quote in a bug report.
        configuration.setExposedHeaders(List.of("Content-Disposition", RequestLogFilter.HEADER));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public Converter<Jwt, AbstractAuthenticationToken> jwtConverter() {
        JwtAuthenticationConverter jwtAuthenticationConverter = new JwtAuthenticationConverter();
        // The user id is the identity provider's stable subject, never an
        // email that can change.
        jwtAuthenticationConverter.setPrincipalClaimName(JwtClaimNames.SUB);
        // Roles come from the identity provider's token, never the database
        // (the role tables were dropped in V10). Scopes are not mapped.
        jwtAuthenticationConverter.setJwtGrantedAuthoritiesConverter(
                new JwtRolesConverter(jwtClaimProperties.rolesClaim()));

        return jwtAuthenticationConverter;
    }

    @Bean
    @ConditionalOnMissingBean
    public JwtDecoder jwtDecoder(OAuth2ResourceServerProperties properties) {
        String issuerUri = properties.getJwt().getIssuerUri();
        NimbusJwtDecoder decoder = JwtDecoders.fromIssuerLocation(issuerUri);

        String audience = jwtClaimProperties.audience();
        if (audience != null && !audience.isBlank()) {
            OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<>(
                    "aud",
                    aud -> aud != null && ((Collection<?>) aud).contains(audience)
            );
            OAuth2TokenValidator<Jwt> defaultValidator = JwtValidators.createDefaultWithIssuer(issuerUri);
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(defaultValidator, audienceValidator));
        }

        return decoder;
    }
}
