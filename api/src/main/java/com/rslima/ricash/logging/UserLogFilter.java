package com.rslima.ricash.logging;

import com.rslima.ricash.web.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Puts the authenticated user into the MDC as {@value #USER}, so every line
 * logged while handling the request (and its access line) says whose it was.
 * The value is {@link AuthenticatedUser#logId}, a pseudonym: the user id
 * itself is usually an email address.
 *
 * <p>{@code SecurityConfiguration} adds it inside Spring Security's filter
 * chain, right after bearer-token authentication, so it also covers requests
 * Spring MVC rejects before reaching a controller (405, 404 for an unknown
 * path). Deliberately not a bean: Spring Boot would also register a Filter
 * bean with the servlet container, where its position relative to Spring
 * Security depends on how the container is set up. {@link RequestLogFilter}
 * clears the MDC.
 */
@RequiredArgsConstructor
public class UserLogFilter extends OncePerRequestFilter {

    public static final String USER = "user";

    private final AuthenticatedUser authenticatedUser;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken principal) {
            MDC.put(USER, authenticatedUser.logId(principal));
        }
        chain.doFilter(request, response);
    }
}
