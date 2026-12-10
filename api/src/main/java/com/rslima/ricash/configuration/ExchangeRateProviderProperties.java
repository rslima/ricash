package com.rslima.ricash.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * External exchange-rate provider settings (EODHD forex, eodhd.com). The base
 * URL defaults to the public API host; override in configuration to point
 * tests at a stub. The API token has no default: application.yml binds it to
 * the {@code EODHD_API_TOKEN} environment variable (the same token the
 * instrument prices use), and fetches are skipped with a warning while it is
 * blank.
 *
 * <p>{@code user-lookups-per-day} and {@code lookups-per-day} cap the provider
 * lookups that users' conversions trigger (a conversion with no stored rate):
 * per user, and across all users, per day (see {@code ProviderLookupBudget}).
 * The daily sweep and the admin fetches are not counted.
 *
 * <p>Two plain properties under the same prefix are read elsewhere:
 * {@code ricash.exchange-rates.refresh-enabled} gates the scheduled daily
 * refresh (see {@code SchedulingConfiguration}) and
 * {@code ricash.exchange-rates.refresh-cron} sets its schedule (fired in
 * America/Sao_Paulo time — see {@code ExchangeRateRefreshScheduler}).
 */
@ConfigurationProperties("ricash.exchange-rates")
public record ExchangeRateProviderProperties(String baseUrl, String apiToken, Integer userLookupsPerDay,
                                             Integer lookupsPerDay) {

    public ExchangeRateProviderProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://eodhd.com/api";
        }
        if (apiToken == null) {
            apiToken = "";
        }
        if (userLookupsPerDay == null) {
            userLookupsPerDay = 25;
        }
        if (lookupsPerDay == null) {
            lookupsPerDay = 1000;
        }
        if (userLookupsPerDay < 0 || lookupsPerDay < 0) {
            throw new IllegalArgumentException("ricash.exchange-rates lookup limits must not be negative");
        }
    }
}
