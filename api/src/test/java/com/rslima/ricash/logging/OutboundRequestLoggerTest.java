package com.rslima.ricash.logging;

import com.rslima.ricash.TestRicashApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Uses the application's own {@code RestClient.Builder}, the one every
 * provider client is built from, so it also proves the logger is registered.
 */
@SpringBootTest
@Import(TestRicashApplication.class)
@ExtendWith(OutputCaptureExtension.class)
class OutboundRequestLoggerTest {

    /** EODHD-style URL: the API token travels in the query string. */
    private static final String URL = "https://eodhd.com/api/search/US0378331005?api_token=s3cr3t-t0ken&fmt=json";

    @Autowired
    private RestClient.Builder builder;

    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        server = MockRestServiceServer.bindTo(builder).build();
    }

    @Test
    void logsHostPathStatusAndDuration_neverTheQueryString(CapturedOutput output) {
        server.expect(requestTo(URL)).andRespond(withSuccess("[]", APPLICATION_JSON));

        builder.build().get().uri(URL).retrieve().body(String.class);

        assertThat(output).containsPattern("GET eodhd.com/api/search/US0378331005 -> 200 in \\d+ms");
        assertThat(output).doesNotContain("s3cr3t-t0ken");
    }

    /** I/O error messages repeat the full URL, token included. */
    @Test
    void logsAFailureByExceptionTypeOnly(CapturedOutput output) {
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("Read timed out: " + URL)));

        assertThatThrownBy(() -> builder.build().get().uri(URL).retrieve().body(String.class))
                .isInstanceOf(ResourceAccessException.class);

        assertThat(output).containsPattern(
                "GET eodhd.com/api/search/US0378331005 failed after \\d+ms: SocketTimeoutException");
        assertThat(output).doesNotContain("s3cr3t-t0ken");
    }
}
