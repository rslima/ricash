package com.rslima.ricash.telemetry;

import com.rslima.ricash.logging.RequestLogFilter;
import io.micrometer.common.KeyValue;
import io.micrometer.observation.ObservationFilter;
import io.micrometer.observation.ObservationPredicate;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.SpanExporters;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * Shapes what the app records and exports as traces and metrics (sent over
 * OTLP when {@code OTLP_EXPORT_ENABLED} is set; see application.yml):
 * <ul>
 * <li>every span goes through {@link ScrubbingSpanExporter} on its way out;</li>
 * <li>a server span carries the request id the caller sees as "Error ID";</li>
 * <li>actuator requests (health checks every few seconds) and SQL run outside
 * any request or job (Flyway at startup, pool housekeeping) are not
 * observed at all, so they add neither traces nor metrics.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class TelemetryConfiguration {

    /** Span attribute holding the {@code X-Request-Id}, to find a trace from a quoted "Error ID". */
    public static final String REQUEST_ID_ATTRIBUTE = "ricash.request_id";

    /**
     * Replaces Boot's own {@code SpanExporters}, which hands spans to every
     * exporter (OTLP in prod) as recorded.
     */
    @Bean
    public SpanExporters spanExporters(ObjectProvider<SpanExporter> spanExporters) {
        return SpanExporters.of(spanExporters.orderedStream().map(ScrubbingSpanExporter::new).toList());
    }

    /**
     * Runs as the server observation stops. {@code RequestLogFilter} sets the
     * header before the rest of the chain, so it is always there by then.
     */
    @Bean
    public ObservationFilter requestIdOnServerSpans() {
        return context -> {
            if (context instanceof ServerRequestObservationContext server && server.getResponse() != null) {
                final var requestId = server.getResponse().getHeader(RequestLogFilter.HEADER);
                if (requestId != null) {
                    server.addHighCardinalityKeyValue(KeyValue.of(REQUEST_ID_ATTRIBUTE, requestId));
                }
            }
            return context;
        };
    }

    @Bean
    public ObservationPredicate noActuatorRequestObservations() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext server
                && isActuator(server.getCarrier().getRequestURI()));
    }

    /**
     * JDBC observations (datasource-micrometer) only inside a traced request
     * or scheduled job. The observation's own parent is no guide: the library
     * opens a no-op scope around the connection, which hides the request's.
     */
    @Bean
    public ObservationPredicate noOrphanJdbcObservations() {
        return (name, context) -> !name.startsWith("jdbc.") || Span.current().getSpanContext().isValid();
    }

    private static boolean isActuator(String path) {
        return path.equals("/actuator") || path.startsWith("/actuator/");
    }
}
