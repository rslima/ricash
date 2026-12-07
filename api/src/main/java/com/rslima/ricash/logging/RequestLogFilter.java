package com.rslima.ricash.logging;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Gives every request an id and logs one access line when it completes.
 *
 * <p>The id is the caller's {@code X-Request-Id} when that is a plausible
 * token, otherwise a new UUIDv7. It goes into the MDC as {@value #REQUEST_ID},
 * so every line logged while handling the request carries it (the prod ECS
 * JSON emits MDC entries as fields), back to the caller in the
 * {@code X-Request-Id} response header, and into JSON:API error documents as
 * the error id.
 *
 * <p>The access line holds the method, the path without its query string
 * (which can carry search text), the status and the duration. Actuator
 * requests (health probes every few seconds) are not logged. Runs ahead of
 * Spring Security, so rejected requests (401) are logged too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class RequestLogFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String REQUEST_ID = "requestId";

    /** Caller-supplied ids end up in every log line, so only short plain tokens are trusted. */
    private static final Pattern PLAUSIBLE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        final var start = System.nanoTime();
        final var requestId = requestId(request.getHeader(HEADER));
        MDC.put(REQUEST_ID, requestId);
        response.setHeader(HEADER, requestId);
        var failed = false;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            // The container turns it into a 500 only after this filter returns.
            failed = true;
            throw e;
        } finally {
            if (!isActuator(request.getRequestURI())) {
                log.info("{} {} {} {}ms", request.getMethod(), request.getRequestURI(),
                        failed ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : response.getStatus(),
                        Duration.ofNanos(System.nanoTime() - start).toMillis());
            }
            MDC.clear();
        }
    }

    private static String requestId(String supplied) {
        return supplied != null && PLAUSIBLE_ID.matcher(supplied).matches()
                ? supplied
                : UuidCreator.getTimeOrderedEpoch().toString();
    }

    private static boolean isActuator(String path) {
        return path.equals("/actuator") || path.startsWith("/actuator/");
    }
}
