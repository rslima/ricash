package com.rslima.ricash.ledgers.exchangerates;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class ExchangeRateRefreshSchedulerTest {

    private final ExchangeRateService exchangeRateService = mock(ExchangeRateService.class);
    private final ExchangeRateRefreshScheduler scheduler = new ExchangeRateRefreshScheduler(exchangeRateService);

    @Test
    void namesTheJobOnEveryLineOfTheRun_andTimesIt(CapturedOutput output) {
        final var jobDuringRun = new AtomicReference<String>();
        when(exchangeRateService.refreshAllKnownRates()).thenAnswer(invocation -> {
            jobDuringRun.set(MDC.get(ExchangeRateRefreshScheduler.JOB));
            return 3;
        });

        scheduler.refreshDailyRates();

        assertThat(jobDuringRun.get()).isEqualTo("exchange-rate-refresh");
        assertThat(MDC.get(ExchangeRateRefreshScheduler.JOB)).isNull();
        assertThat(output).containsPattern("Scheduled exchange rate refresh done in \\d+ms: 3 rate\\(s\\) refreshed");
    }
}
