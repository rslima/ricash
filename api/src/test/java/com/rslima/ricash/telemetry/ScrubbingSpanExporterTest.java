package com.rslima.ricash.telemetry;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class ScrubbingSpanExporterTest {

    private static final String TOKEN = "s3cr3t-t0ken";
    private static final String EODHD_URL = "https://eodhd.com/api/eod/AAPL.US?api_token=" + TOKEN + "&fmt=json";

    private final InMemorySpanExporter exported = InMemorySpanExporter.create();
    private SdkTracerProvider tracerProvider;
    private Tracer tracer;

    @BeforeEach
    void setUp() {
        tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(new ScrubbingSpanExporter(exported)))
                .build();
        tracer = tracerProvider.get("test");
    }

    @AfterEach
    void tearDown() {
        tracerProvider.close();
    }

    @Test
    void urlAttributesLoseTheirQueryStringAndFragment() {
        var span = export(s -> s
                .setAttribute("http.url", EODHD_URL)
                .setAttribute("url.full", "https://ricash.app/v1/ledgers/home/transactions?description=Groceries#top")
                .setAttribute("http.target", "/v1/ledgers/home/transactions#top")
                .setAttribute("url.query", "description=Groceries"));

        assertThat(span.getAttributes().get(AttributeKey.stringKey("http.url")))
                .isEqualTo("https://eodhd.com/api/eod/AAPL.US");
        assertThat(span.getAttributes().get(AttributeKey.stringKey("url.full")))
                .isEqualTo("https://ricash.app/v1/ledgers/home/transactions");
        assertThat(span.getAttributes().get(AttributeKey.stringKey("http.target")))
                .isEqualTo("/v1/ledgers/home/transactions");
        assertThat(span.getAttributes().get(AttributeKey.stringKey("url.query"))).isNull();
    }

    @Test
    void secretParametersAreMaskedInAnyStringAttribute() {
        var span = export(s -> s.setAttribute("uri", "/api/eod/AAPL.US?api_token=" + TOKEN + "&fmt=json"));

        assertThat(span.getAttributes().get(AttributeKey.stringKey("uri")))
                .isEqualTo("/api/eod/AAPL.US?api_token=***&fmt=json");
    }

    @Test
    void exceptionsKeepTheirTypeOnly() {
        var span = export(s -> s
                .recordException(new IllegalArgumentException("Account 'Groceries' has 1234.56"))
                .setStatus(StatusCode.ERROR, "Account 'Groceries' has 1234.56"));

        assertThat(span.getEvents()).singleElement().satisfies(event -> {
            assertThat(event.getName()).isEqualTo("exception");
            assertThat(event.getAttributes()).isEqualTo(Attributes.of(
                    AttributeKey.stringKey("exception.type"), IllegalArgumentException.class.getName()));
        });
        assertThat(span.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(span.getStatus().getDescription()).isEmpty();
        assertThat(span.toString()).doesNotContain("Groceries", "1234.56");
    }

    @Test
    void anIoErrorRepeatingTheUrlLeavesNoTokenAnywhere() {
        var span = export(s -> s
                .setAttribute("http.url", EODHD_URL)
                .recordException(new RuntimeException("I/O error on GET request for \"" + EODHD_URL + "\""))
                .setStatus(StatusCode.ERROR, "I/O error on GET request for \"" + EODHD_URL + "\""));

        assertThat(span.toString()).doesNotContain(TOKEN);
    }

    @Test
    void otherAttributesAndEventsPassThrough() {
        var span = export(s -> s
                .setAttribute("http.status_code", 200L)
                .setAttribute("outcome", "SUCCESS")
                .addEvent("retry", Attributes.of(AttributeKey.longKey("attempt"), 2L)));

        assertThat(span.getAttributes().get(AttributeKey.longKey("http.status_code"))).isEqualTo(200L);
        assertThat(span.getAttributes().get(AttributeKey.stringKey("outcome"))).isEqualTo("SUCCESS");
        assertThat(span.getEvents()).singleElement().satisfies(event ->
                assertThat(event.getAttributes().get(AttributeKey.longKey("attempt"))).isEqualTo(2L));
    }

    private SpanData export(Consumer<io.opentelemetry.api.trace.Span> recorder) {
        var span = tracer.spanBuilder("test").startSpan();
        recorder.accept(span);
        span.end();
        return exported.getFinishedSpanItems().getFirst();
    }
}
