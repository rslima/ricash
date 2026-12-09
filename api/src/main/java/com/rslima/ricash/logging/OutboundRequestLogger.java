package com.rslima.ricash.logging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.Duration;

/**
 * Logs one line per call to an external API (EODHD, for instrument prices and
 * exchange rates): method, host and path, status and duration. Registered on
 * the auto-configured {@code RestClient.Builder}, which every provider client
 * is built from.
 *
 * <p>The query string is never logged: EODHD takes its API token there. For
 * the same reason a failure logs only the exception type, since I/O error
 * messages repeat the full URL; the calling service logs the failure with
 * its own context.
 */
@Component
@Slf4j
public class OutboundRequestLogger implements RestClientCustomizer, ClientHttpRequestInterceptor {

    @Override
    public void customize(RestClient.Builder builder) {
        builder.requestInterceptor(this);
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        final var start = System.nanoTime();
        final var target = request.getURI().getHost() + request.getURI().getRawPath();
        try {
            final var response = execution.execute(request, body);
            log.info("{} {} -> {} in {}ms", request.getMethod(), target, response.getStatusCode().value(),
                    elapsedMillis(start));
            return response;
        } catch (IOException | RuntimeException e) {
            log.info("{} {} failed after {}ms: {}", request.getMethod(), target, elapsedMillis(start),
                    e.getClass().getSimpleName());
            throw e;
        }
    }

    private static long elapsedMillis(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }
}
