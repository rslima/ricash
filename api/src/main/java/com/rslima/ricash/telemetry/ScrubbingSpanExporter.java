package com.rslima.ricash.telemetry;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.AttributeType;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.DelegatingSpanData;
import io.opentelemetry.sdk.trace.data.EventData;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.data.StatusData;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Scrubs every span before the wrapped exporter sends it anywhere, whatever
 * recorded it (HTTP server, the EODHD client, JDBC, scheduled jobs):
 * <ul>
 * <li>URL attributes lose their query string and fragment. EODHD takes its API
 * token there, and the transaction filters carry search text.</li>
 * <li>Exception events keep only {@code exception.type}. Messages and stack
 * traces can quote names and amounts (an {@code IllegalArgumentException}),
 * row values (a PostgreSQL error detail) or the full URL, token included (an
 * I/O error).</li>
 * <li>A status keeps its code but loses its description, which is the
 * exception message.</li>
 * <li>Any other {@code ...token=}, {@code ...key=} or {@code ...secret=}
 * parameter left in a string attribute is masked.</li>
 * </ul>
 * Exported log records are not scrubbed here: they carry exactly what the
 * console log does, which the logging rules govern statement by statement.
 */
public final class ScrubbingSpanExporter implements SpanExporter {

    static final String MASK = "***";

    private static final Set<String> URL_KEYS = Set.of("http.url", "url.full", "http.target");
    private static final Set<String> DROPPED_KEYS = Set.of("url.query");
    private static final String EXCEPTION_EVENT = "exception";
    private static final AttributeKey<String> EXCEPTION_TYPE = AttributeKey.stringKey("exception.type");
    private static final Pattern SECRET_PARAMETER =
            Pattern.compile("(?i)([a-z0-9_.-]*(?:token|key|secret|password)=)[^&\\s\"'#]+");

    private final SpanExporter delegate;

    public ScrubbingSpanExporter(SpanExporter delegate) {
        this.delegate = delegate;
    }

    @Override
    public CompletableResultCode export(Collection<SpanData> spans) {
        return delegate.export(spans.stream().map(ScrubbingSpanExporter::scrub).toList());
    }

    @Override
    public CompletableResultCode flush() {
        return delegate.flush();
    }

    @Override
    public CompletableResultCode shutdown() {
        return delegate.shutdown();
    }

    @Override
    public String toString() {
        return "ScrubbingSpanExporter{" + delegate + "}";
    }

    private static SpanData scrub(SpanData span) {
        final var attributes = scrub(span.getAttributes());
        final var events = span.getEvents().stream().map(ScrubbingSpanExporter::scrub).toList();
        final var status = span.getStatus().getDescription().isEmpty()
                ? span.getStatus()
                : StatusData.create(span.getStatus().getStatusCode(), "");
        return new DelegatingSpanData(span) {
            @Override
            public Attributes getAttributes() {
                return attributes;
            }

            @Override
            public List<EventData> getEvents() {
                return events;
            }

            @Override
            public StatusData getStatus() {
                return status;
            }
        };
    }

    private static EventData scrub(EventData event) {
        if (EXCEPTION_EVENT.equals(event.getName())) {
            final var type = event.getAttributes().get(EXCEPTION_TYPE);
            return EventData.create(event.getEpochNanos(), event.getName(),
                    type == null ? Attributes.empty() : Attributes.of(EXCEPTION_TYPE, type));
        }
        return EventData.create(event.getEpochNanos(), event.getName(), scrub(event.getAttributes()),
                event.getTotalAttributeCount());
    }

    private static Attributes scrub(Attributes attributes) {
        final AttributesBuilder builder = Attributes.builder();
        attributes.forEach((key, value) -> {
            if (DROPPED_KEYS.contains(key.getKey())) {
                return;
            }
            if (key.getType() == AttributeType.STRING) {
                final var text = URL_KEYS.contains(key.getKey()) ? withoutQuery((String) value) : (String) value;
                builder.put(AttributeKey.stringKey(key.getKey()), maskSecrets(text));
            } else {
                copy(builder, key, value);
            }
        });
        return builder.build();
    }

    private static String withoutQuery(String url) {
        final var end = url.indexOf('?') >= 0 ? url.indexOf('?') : url.indexOf('#');
        return end >= 0 ? url.substring(0, end) : url;
    }

    private static String maskSecrets(String text) {
        return SECRET_PARAMETER.matcher(text).replaceAll("$1" + MASK);
    }

    @SuppressWarnings("unchecked")
    private static <T> void copy(AttributesBuilder builder, AttributeKey<T> key, Object value) {
        builder.put(key, (T) value);
    }
}
