package com.rslima.ricash.ledgers.instruments;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;

/**
 * Daily refresh of external prices for every ACTIVE instrument with an ISIN.
 * Registered (and scheduling enabled) by {@code SchedulingConfiguration};
 * disable via {@code ricash.instrument-prices.refresh-enabled=false}.
 */
@RequiredArgsConstructor
@Slf4j
public class InstrumentPriceRefreshScheduler {

    /** MDC key naming the job on every line its run logs (cf. requestId for requests). */
    static final String JOB = "job";

    private final InstrumentPriceService instrumentPriceService;

    @Scheduled(cron = "${ricash.instrument-prices.refresh-cron:0 30 6 * * *}")
    public void refreshDailyPrices() {
        MDC.put(JOB, "instrument-price-refresh");
        final var start = System.nanoTime();
        try {
            log.info("Starting scheduled instrument price refresh");
            int refreshed = instrumentPriceService.refreshAllActivePrices();
            log.info("Scheduled instrument price refresh done in {}ms: {} instrument(s) refreshed",
                    Duration.ofNanos(System.nanoTime() - start).toMillis(), refreshed);
        } finally {
            MDC.remove(JOB);
        }
    }
}
