package com.rslima.ricash.web;

import com.rslima.ricash.configuration.JwtClaimProperties;
import com.rslima.ricash.users.LegacyUserLinker;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Before any controller runs, moves a user created before V17 (keyed by the
 * token's preferred_username) to their token subject, so every handler finds
 * their data under the subject. A Spring MVC interceptor rather than a
 * filter, so a database failure here reaches {@link GlobalExceptionHandler}
 * like any other.
 */
@RequiredArgsConstructor
public class LegacyUserLinkInterceptor implements HandlerInterceptor {

    private final LegacyUserLinker linker;
    private final AuthenticatedUser authenticatedUser;
    private final JwtClaimProperties jwtClaimProperties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken principal) {
            linker.link(authenticatedUser.userId(principal),
                    principal.getToken().getClaimAsString(jwtClaimProperties.legacyUserClaim()));
        }
        return true;
    }
}
