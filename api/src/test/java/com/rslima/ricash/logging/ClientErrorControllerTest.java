package com.rslima.ricash.logging;

import com.rslima.ricash.configuration.SecurityConfiguration;
import com.rslima.ricash.testsupport.WebTestConfiguration;
import com.toedter.spring.hateoas.jsonapi.JsonApiMediaTypeConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ClientErrorController.class)
@ImportAutoConfiguration(JsonApiMediaTypeConfiguration.class)
@Import({WebTestConfiguration.class, SecurityConfiguration.class, ClientErrorControllerTest.Metrics.class})
@ExtendWith(OutputCaptureExtension.class)
class ClientErrorControllerTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Metrics {
        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }

    private static final String RENDER_ERROR = """
            {"kind": "RENDER",
             "message": "Cannot read properties of undefined (reading 'balance')",
             "stack": "TypeError: Cannot read properties of undefined\\n    at Accounts (https://ricash.app/assets/Accounts-abc.js:1:2345)",
             "route": "/ledgers/home/accounts",
             "release": "bfb537f",
             "platform": "web"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        meterRegistry.clear();
    }

    @Test
    void report_logsOneWarnLineAndCountsIt(CapturedOutput output) throws Exception {
        mockMvc.perform(post("/v1/client-errors").with(jwtFor("someone"))
                        .contentType(JSON_API_VALUE).content(RENDER_ERROR))
                .andExpect(status().isNoContent());

        assertThat(output).containsPattern("WARN .*Client error RENDER on web at /ledgers/home/accounts "
                + "\\(release bfb537f\\): Cannot read properties of undefined \\(reading 'balance'\\)");
        assertThat(meterRegistry.get(ClientErrorController.METRIC)
                .tags("kind", "render", "platform", "web").counter().count()).isEqualTo(1);
    }

    @Test
    void construction_registersEveryKindAndPlatformAtZero() {
        var registry = new SimpleMeterRegistry();

        new ClientErrorController(registry);

        var counters = registry.find(ClientErrorController.METRIC).counters();
        assertThat(counters).hasSize(ClientErrorKind.values().length * 3)
                .allSatisfy(counter -> assertThat(counter.count()).isZero());
        assertThat(registry.find(ClientErrorController.METRIC).tags("kind", "chunk-load", "platform", "ios").counter())
                .isNotNull();
    }

    @Test
    void report_multiLineMessage_staysOnOneLine(CapturedOutput output) throws Exception {
        mockMvc.perform(post("/v1/client-errors").with(jwtFor("someone")).contentType(JSON_API_VALUE)
                        .content("""
                                {"kind": "UNHANDLED", "message": "first\\nsecond", "route": "/", "platform": "android"}
                                """))
                .andExpect(status().isNoContent());

        assertThat(output).contains("Client error UNHANDLED on android at / (release unknown): first second");
    }

    /** Like every POST without a bearer token, CSRF protection turns it away before authentication. */
    @Test
    void report_withoutAuthentication_isForbidden() throws Exception {
        mockMvc.perform(post("/v1/client-errors").contentType(JSON_API_VALUE).content(RENDER_ERROR))
                .andExpect(status().isForbidden());

        assertThat(meterRegistry.find(ClientErrorController.METRIC).counter()).isNull();
    }

    @Test
    void report_routeWithQueryString_isRejected() throws Exception {
        expectBadRequest(RENDER_ERROR.replace("/ledgers/home/accounts", "/callback?code=abc&state=xyz"));
    }

    @Test
    void report_routeWithFragment_isRejected() throws Exception {
        expectBadRequest(RENDER_ERROR.replace("/ledgers/home/accounts", "/ledgers#top"));
    }

    @Test
    void report_unknownKind_isRejected() throws Exception {
        expectBadRequest(RENDER_ERROR.replace("RENDER", "SOMETHING"));
    }

    @Test
    void report_unknownPlatform_isRejected() throws Exception {
        expectBadRequest(RENDER_ERROR.replace("\"web\"", "\"desktop\""));
    }

    @Test
    void report_blankMessage_isRejected() throws Exception {
        expectBadRequest(RENDER_ERROR.replace("Cannot read properties of undefined (reading 'balance')", " "));
    }

    @Test
    void report_overlongMessage_isRejected() throws Exception {
        expectBadRequest(RENDER_ERROR.replace("Cannot read properties of undefined (reading 'balance')", "x".repeat(501)));
    }

    @Test
    void report_overlongStack_isRejected() throws Exception {
        expectBadRequest(RENDER_ERROR.replace("TypeError: Cannot read properties of undefined", "x".repeat(4001)));
    }

    private void expectBadRequest(String body) throws Exception {
        mockMvc.perform(post("/v1/client-errors").with(jwtFor("someone")).contentType(JSON_API_VALUE).content(body))
                .andExpect(status().isBadRequest());

        assertThat(meterRegistry.find(ClientErrorController.METRIC).counter()).isNull();
    }
}
