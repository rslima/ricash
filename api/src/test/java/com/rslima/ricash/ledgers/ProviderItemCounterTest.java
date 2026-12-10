package com.rslima.ricash.ledgers;

import com.rslima.ricash.ledgers.ProviderItemCounter.Job;
import com.rslima.ricash.ledgers.ProviderItemCounter.Result;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderItemCounterTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @Test
    void construction_registersEverySweepAndResultAtZero() {
        new ProviderItemCounter(registry);

        assertThat(registry.find(ProviderItemCounter.METRIC).counters())
                .hasSize(Job.values().length * Result.values().length)
                .allSatisfy(counter -> assertThat(counter.count()).isZero());
    }

    @Test
    void count_tagsTheSweepAndResult() {
        var counter = new ProviderItemCounter(registry);

        counter.count(Job.INSTRUMENT_PRICE_REFRESH, Result.UNAVAILABLE, 3);

        assertThat(registry.get(ProviderItemCounter.METRIC)
                .tags("sweep", "instrument-price-refresh", "result", "unavailable").counter().count())
                .isEqualTo(3);
    }

    @Test
    void noTagIsNamedJob() {
        new ProviderItemCounter(registry);

        // Prometheus translation of OTLP overwrites a "job" tag with the service name.
        assertThat(registry.find(ProviderItemCounter.METRIC).counters())
                .allSatisfy(counter -> assertThat(counter.getId().getTag("job")).isNull());
    }
}
