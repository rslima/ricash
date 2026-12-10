package com.rslima.ricash.ledgers;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.Locale;

/**
 * Counts what the market-data jobs did with each item, as the metric
 * {@value #METRIC} tagged {@value #SWEEP_TAG} and {@value #RESULT_TAG}. A job
 * that runs fine can still leave items without data (the provider has no
 * quote, the quota ran out), which only these counts show.
 *
 * <p>Both tags come from closed enums, so the metric's series stay bounded:
 * never tag it with a currency, ISIN, ledger or user. Every combination is
 * registered at zero on construction: a series that first appears already at
 * 1 shows no increase in PromQL, so the first item counted after a restart
 * would otherwise be invisible to the Grafana alerts.
 */
public class ProviderItemCounter {

    public static final String METRIC = "ricash.provider.items";

    /**
     * Names the job, but is not called {@code job}: the OTLP-to-Prometheus
     * translation (Grafana Cloud's included) sets the {@code job} label from
     * the service name, overwriting a tag of that name.
     */
    public static final String SWEEP_TAG = "sweep";

    public static final String RESULT_TAG = "result";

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
        /** Re-fetch only: the provider's value matches, or the row was deleted meanwhile. */
        UNCHANGED,
        /**
         * Left alone on purpose. No sweep skips items since manual exchange
         * rates became separate per-user rows; kept so the dashboard's series
         * stay continuous.
         */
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
        for (var job : Job.values()) {
            for (var result : Result.values()) {
                counter(job, result);
            }
        }
    }

    public void count(Job job, Result result) {
        count(job, result, 1);
    }

    public void count(Job job, Result result, int items) {
        counter(job, result).increment(items);
    }

    private Counter counter(Job job, Result result) {
        return meterRegistry.counter(METRIC, SWEEP_TAG, job.tag(), RESULT_TAG, result.tag());
    }
}
