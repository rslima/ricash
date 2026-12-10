package com.rslima.ricash.telemetry;

import com.rslima.ricash.TestRicashApplication;
import com.rslima.ricash.logging.RequestLogFilter;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Traces as the exporter receives them, with the application's own wiring:
 * the in-memory exporter below is wrapped like the OTLP one in prod.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
@Import({TestRicashApplication.class, TelemetryTracingTest.ExporterConfiguration.class})
class TelemetryTracingTest {

    private static final String TOKEN = "s3cr3t-t0ken";
    private static final String EODHD_URL = "https://eodhd.com/api/search/US0378331005?api_token=" + TOKEN + "&fmt=json";

    @TestConfiguration(proxyBeanMethods = false)
    static class ExporterConfiguration {
        @Bean
        InMemorySpanExporter inMemorySpanExporter() {
            return InMemorySpanExporter.create();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RestClient.Builder restClientBuilder;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private SdkTracerProvider tracerProvider;

    @Autowired
    private InMemorySpanExporter exporter;

    @BeforeEach
    void setUp() {
        exported(); // drops spans left over from context startup
        exporter.reset();
    }

    @Test
    void serverSpanCarriesTheRequestIdButNotTheQueryString() throws Exception {
        var response = mockMvc.perform(get("/v1/ledgers/no-such-ledger/transactions")
                        .param("description", "Groceries")
                        .with(jwtFor("telemetry-user")))
                .andExpect(status().isNotFound())
                .andReturn().getResponse();

        var server = single(exported(), SpanKind.SERVER);
        assertThat(server.getAttributes().get(AttributeKey.stringKey(TelemetryConfiguration.REQUEST_ID_ATTRIBUTE)))
                .isEqualTo(response.getHeader(RequestLogFilter.HEADER));
        assertThat(server.getAttributes().get(AttributeKey.stringKey("http.url")))
                .isEqualTo("/v1/ledgers/no-such-ledger/transactions");
        assertThat(server.toString()).doesNotContain("Groceries");
    }

    @Test
    void sqlRunDuringARequestIsTracedInsideIt_withoutParameterValues() throws Exception {
        mockMvc.perform(get("/v1/ledgers/no-such-ledger/accounts").with(jwtFor("telemetry-user")))
                .andExpect(status().isNotFound());

        var spans = exported();
        var server = single(spans, SpanKind.SERVER);
        var jdbc = spans.stream().filter(span -> span.getName().startsWith("query")).toList();
        assertThat(jdbc).isNotEmpty().allSatisfy(span -> {
            assertThat(span.getTraceId()).isEqualTo(server.getTraceId());
            assertThat(span.toString()).doesNotContain("no-such-ledger", "telemetry-user");
        });
    }

    @Test
    void sqlOutsideAnyRequestOrJobIsNotTraced() {
        jdbcClient.sql("SELECT 1").query(Integer.class).single();

        assertThat(exported()).isEmpty();
    }

    @Test
    void exportedTelemetryNamesItsProcess() throws Exception {
        mockMvc.perform(get("/v1/ledgers/no-such-ledger/accounts").with(jwtFor("telemetry-user")))
                .andExpect(status().isNotFound());

        var instance = single(exported(), SpanKind.SERVER).getResource()
                .getAttribute(AttributeKey.stringKey("service.instance.id"));
        var hostname = System.getenv("HOSTNAME");
        if (hostname != null) {
            assertThat(instance).isEqualTo(hostname);
        } else {
            assertThat(UUID.fromString(instance)).isNotNull();
        }
    }

    @Test
    void actuatorRequestsAreNotTraced() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

        assertThat(exported()).isEmpty();
    }

    /** The I/O error message repeats the full URL, token included; so does the client span's URL. */
    @Test
    void failedProviderCallLeavesNoTokenInItsSpan() {
        var server = MockRestServiceServer.bindTo(restClientBuilder).build();
        server.expect(requestTo(EODHD_URL))
                .andRespond(withException(new SocketTimeoutException("Read timed out: " + EODHD_URL)));

        assertThatThrownBy(() -> restClientBuilder.build().get().uri(EODHD_URL).retrieve().body(String.class))
                .isInstanceOf(ResourceAccessException.class);

        var client = single(exported(), SpanKind.CLIENT);
        assertThat(client.getAttributes().get(AttributeKey.stringKey("http.url")))
                .isEqualTo("https://eodhd.com/api/search/US0378331005");
        assertThat(client.getEvents()).isNotEmpty();
        assertThat(client.toString()).doesNotContain(TOKEN, "Read timed out");
    }

    private List<SpanData> exported() {
        assertThat(tracerProvider.forceFlush().join(10, TimeUnit.SECONDS).isSuccess()).isTrue();
        return exporter.getFinishedSpanItems();
    }

    private static SpanData single(List<SpanData> spans, SpanKind kind) {
        var matching = spans.stream().filter(span -> span.getKind() == kind).toList();
        assertThat(matching).as("%s spans among %s", kind, spans).hasSize(1);
        return matching.getFirst();
    }
}
