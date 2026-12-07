package com.rslima.ricash.web;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** Resolves the application user id from the authenticated JWT. */
@Component
public class AuthenticatedUser {

    public String userId(JwtAuthenticationToken principal) {
        return principal.getName();
    }
}
