package com.rslima.ricash.telemetry;

import com.rslima.ricash.logging.RequestLogFilter;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;

class OpenTelemetryLogExportTest {

    private static final Logger log = LoggerFactory.getLogger(OpenTelemetryLogExportTest.class);

    private final InMemoryLogRecordExporter exported = InMemoryLogRecordExporter.create();
    private OpenTelemetrySdk openTelemetry;
    private OpenTelemetryLogExport logExport;

    @BeforeEach
    void setUp() {
        openTelemetry = OpenTelemetrySdk.builder()
                .setLoggerProvider(SdkLoggerProvider.builder()
                        .addLogRecordProcessor(SimpleLogRecordProcessor.create(exported))
                        .build())
                .build();
        logExport = new OpenTelemetryLogExport(openTelemetry);
        logExport.afterPropertiesSet();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
        logExport.destroy();
        openTelemetry.close();
    }

    @Test
    void exportsEachLineWithTheCorrelationMdcEntries() {
        MDC.put(RequestLogFilter.REQUEST_ID, "req-1");
        MDC.put("job", "exchange-rate-refresh");
        MDC.put("unrelated", "not exported");

        log.info("Refreshed {} rate(s)", 3);

        assertThat(exported.getFinishedLogRecordItems()).singleElement().satisfies(record -> {
            assertThat(record.getBodyValue().asString()).isEqualTo("Refreshed 3 rate(s)");
            assertThat(record.getAttributes().get(AttributeKey.stringKey("requestId"))).isEqualTo("req-1");
            assertThat(record.getAttributes().get(AttributeKey.stringKey("job"))).isEqualTo("exchange-rate-refresh");
            assertThat(record.getAttributes().get(AttributeKey.stringKey("unrelated"))).isNull();
        });
    }

    @Test
    void exportsKeyValuePairsAsAttributes() {
        log.atWarn().addKeyValue("stack", "TypeError: boom").log("Client error");

        assertThat(exported.getFinishedLogRecordItems()).singleElement().satisfies(record ->
                assertThat(record.getAttributes().get(AttributeKey.stringKey("stack"))).isEqualTo("TypeError: boom"));
    }

    @Test
    void stopsExportingOnceDestroyed() {
        logExport.destroy();

        log.info("After shutdown");

        assertThat(exported.getFinishedLogRecordItems()).isEmpty();
        logExport.afterPropertiesSet(); // for tearDown
    }
}
