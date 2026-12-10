package com.rslima.ricash.logging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where the frontend reports its own failures (render errors, uncaught
 * exceptions, chunks that fail to load, token renewal failures), which
 * otherwise reach only the user's browser console. API errors are not
 * reported here: the backend already logs them under their request id.
 *
 * <p>Each report is one WARN line, which the MDC tags with the request id and
 * the user pseudonym, with the stack in a separate {@code stack} field (the
 * prod JSON log and the exported log record carry it; the dev console does
 * not). It is also counted in {@value #METRIC}, tagged {@code kind} and
 * {@code platform}. Reporting needs a signed-in user, so a failed sign-in
 * cannot be reported.
 */
@RestController
@RequestMapping("/v1/client-errors")
@Slf4j
public class ClientErrorController {

    public static final String METRIC = "ricash.client.errors";

    private final MeterRegistry meterRegistry;

    public ClientErrorController(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        // Every series exists from startup at zero: one that first appears
        // already at 1 shows no increase in PromQL, so the first report after
        // a restart would be invisible to the Grafana alert.
        for (var kind : ClientErrorKind.values()) {
            for (var platform : ClientErrorReport.PLATFORMS.split("\\|")) {
                counter(kind, platform);
            }
        }
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@Valid @RequestBody ClientErrorReport report) {
        counter(report.kind(), report.platform()).increment();

        var line = log.atWarn();
        if (report.stack() != null && !report.stack().isBlank()) {
            line = line.addKeyValue("stack", report.stack());
        }
        line.log("Client error {} on {} at {} (release {}): {}", report.kind(), report.platform(), report.route(),
                report.release() == null || report.release().isBlank() ? "unknown" : report.release(),
                oneLine(report.message()));
    }

    private Counter counter(ClientErrorKind kind, String platform) {
        return meterRegistry.counter(METRIC, "kind", kind.tag(), "platform", platform);
    }

    /** Keeps the report on one console line. */
    private static String oneLine(String text) {
        return text.strip().replaceAll("\\s+", " ");
    }
}
