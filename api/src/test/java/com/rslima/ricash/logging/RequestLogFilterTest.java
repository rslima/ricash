package com.rslima.ricash.logging;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
class RequestLogFilterTest {

    private final RequestLogFilter filter = new RequestLogFilter();

    @Test
    void logsOneAccessLine_withoutTheQueryString(CapturedOutput output) throws Exception {
        final var request = new MockHttpServletRequest("GET", "/v1/ledgers/main/transactions");
        request.setQueryString("description=rent");

        filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> ((HttpServletResponse) res).setStatus(201));

        assertThat(output).containsPattern("GET /v1/ledgers/main/transactions 201 \\d+ms");
        assertThat(output).doesNotContain("rent");
    }

    @Test
    void generatesARequestId_putsItInTheMdcAndTheResponse_thenClearsTheMdc() throws Exception {
        final var seenInMdc = new AtomicReference<String>();
        final var response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/v1/ledgers"), response,
                (req, res) -> seenInMdc.set(MDC.get(RequestLogFilter.REQUEST_ID)));

        assertThat(seenInMdc.get()).matches("[0-9a-f-]{36}");
        assertThat(response.getHeader(RequestLogFilter.HEADER)).isEqualTo(seenInMdc.get());
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    void keepsAPlausibleIncomingRequestId() throws Exception {
        final var request = new MockHttpServletRequest("GET", "/v1/ledgers");
        request.addHeader(RequestLogFilter.HEADER, "frontend-4f2a.91");
        final var response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(RequestLogFilter.HEADER)).isEqualTo("frontend-4f2a.91");
    }

    /** The id is repeated in every log line, so a crafted one could forge lines. */
    @Test
    void replacesAnImplausibleIncomingRequestId() throws Exception {
        final var request = new MockHttpServletRequest("GET", "/v1/ledgers");
        request.addHeader(RequestLogFilter.HEADER, "x\nERROR forged line");
        final var response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(RequestLogFilter.HEADER)).matches("[0-9a-f-]{36}");
    }

    @Test
    void healthProbesAreNotLogged(CapturedOutput output) throws Exception {
        filter.doFilter(new MockHttpServletRequest("GET", "/actuator/health/liveness"),
                new MockHttpServletResponse(), (req, res) -> { });

        assertThat(output).doesNotContain("/actuator/health");
    }

    /** The container only turns an escaped exception into a 500 after the filter returns. */
    @Test
    void anEscapingException_isLoggedAs500AndRethrown(CapturedOutput output) {
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/v1/ledgers"),
                new MockHttpServletResponse(), (req, res) -> {
                    throw new IllegalStateException("boom");
                }))
                .isInstanceOf(IllegalStateException.class);

        assertThat(output).containsPattern("GET /v1/ledgers 500 \\d+ms");
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }
}
