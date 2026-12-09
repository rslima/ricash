package com.rslima.ricash.web;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Resolves the application user id, and whether they are an admin, from the authenticated JWT. */
@Component
public class AuthenticatedUser {

    /**
     * The identity provider role that unlocks the admin-only endpoints
     * ({@code SecurityConfiguration} grants it as {@code ROLE_admin}).
     */
    public static final String ADMIN_ROLE = "admin";

    private static final String ADMIN_AUTHORITY = "ROLE_" + ADMIN_ROLE;

    /** Hex digits of the user id's SHA-256 kept in {@link #logId}. */
    private static final int LOG_ID_LENGTH = 8;

    public String userId(JwtAuthenticationToken principal) {
        return principal.getName();
    }

    public boolean isAdmin(JwtAuthenticationToken principal) {
        return principal.getAuthorities().stream()
                .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
    }

    /**
     * A short, stable pseudonym for the user, for log lines. The user id is the
     * {@code preferred_username} claim, which the Auth0 action fills with the
     * email address when there is no username, so it never goes into a log.
     */
    public String logId(JwtAuthenticationToken principal) {
        try {
            final var digest = MessageDigest.getInstance("SHA-256")
                    .digest(userId(principal).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(Arrays.copyOf(digest, LOG_ID_LENGTH / 2));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is a required JDK algorithm", e);
        }
    }
}
