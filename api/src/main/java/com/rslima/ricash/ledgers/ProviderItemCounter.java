package com.rslima.ricash.ledgers;

import io.micrometer.core.instrument.MeterRegistry;

import java.util.Locale;

/**
 * Counts what the market-data jobs did with each item, as the metric
 * {@value #METRIC} tagged {@code job} and {@code result}. A job that runs
 * fine can still leave items without data (the provider has no quote, the
 * quota ran out), which only these counts show.
 *
 * <p>Both tags come from closed enums, so the metric's series stay bounded:
 * never tag it with a currency, ISIN, ledger or user.
 */
public class ProviderItemCounter {

    public static final String METRIC = "ricash.provider.items";

    /**
     * The tag value is the name in kebab case, which for the two daily sweeps
     * is also the MDC {@code job} their log lines carry.
     */
    public enum Job {
        /** Daily sweep; an item is a currency pair. */
        EXCHANGE_RATE_REFRESH,
        /** Admin re-fetch of stored provider rates; an item is a stored rate. */
        EXCHANGE_RATE_REFETCH,
        /** Daily sweep; an item is an instrument. */
        INSTRUMENT_PRICE_REFRESH;

        String tag() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    public enum Result {
        /** New data saved. */
        REFRESHED,
        /** Re-fetch only: the provider's value differs and was saved. */
        CHANGED,
        /** Re-fetch only: the provider's value matches, or a manual rate replaced the row. */
        UNCHANGED,
        /** Left alone on purpose, e.g. a manual rate entered for today. */
        SKIPPED,
        /** The provider answered without data for the item. */
        UNAVAILABLE,
        /** The call or the save failed. */
        FAILED;

        String tag() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final MeterRegistry meterRegistry;

    public ProviderItemCounter(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void count(Job job, Result result) {
        count(job, result, 1);
    }

    public void count(Job job, Result result, int items) {
        meterRegistry.counter(METRIC, "job", job.tag(), "result", result.tag()).increment(items);
    }
}
