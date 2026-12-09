package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.configuration.ExchangeRateProviderProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Fetches exchange rates from EODHD's forex end-of-day data (eodhd.com), read
 * from the EOD endpoint as {@code /eod/{FROM}{TO}.FOREX}.
 *
 * <p>The rate for a date is the close of the latest bar on or before it,
 * looked up within {@link #LOOKBACK_DAYS}, so weekends and holidays get the
 * last close before them. Bars are dated by UTC day and the current day's bar
 * is still moving until the day ends. When EODHD has no usable bar for the
 * pair as asked, the inverse pair's close is inverted.
 */
@RequiredArgsConstructor
@Slf4j
public class ExternalExchangeRateService {

    private static final int RATE_SCALE = 6;

    /** Covers weekends and holiday runs, which have no bar of their own for some pairs. */
    private static final int LOOKBACK_DAYS = 10;

    private final RestClient restClient;
    private final ExchangeRateProviderProperties properties;

    /**
     * EODHD EOD bar (bare JSON array response, ascending by date):
     * {"date":"2026-12-08","open":1.08712,...,"close":1.08646,"adjusted_close":1.08646,"volume":20165148}
     */
    record EodBar(String date, BigDecimal close) {
    }

    /**
     * Fetches the rate converting one unit of {@code fromCurrency} into
     * {@code toCurrency} on {@code date}.
     *
     * @return the rate; empty when no token is configured, the provider is
     *         unavailable, or neither the pair nor its inverse has a close in
     *         the lookback window
     */
    public Optional<BigDecimal> fetchRate(String fromCurrency, String toCurrency, LocalDate date) {
        final String from = fromCurrency.toUpperCase(Locale.ROOT);
        final String to = toCurrency.toUpperCase(Locale.ROOT);

        if (apiToken().isBlank()) {
            log.warn("No EODHD API token configured (ricash.exchange-rates.api-token); skipping rate fetch {} -> {}",
                    from, to);
            return Optional.empty();
        }

        Optional<BigDecimal> direct = latestClose(from + to + ".FOREX", date);
        if (direct.isPresent()) {
            BigDecimal rate = direct.get().setScale(RATE_SCALE, RoundingMode.HALF_UP);
            log.info("Fetched EODHD rate {} -> {} = {} for {}", from, to, rate, date);
            return Optional.of(rate);
        }

        Optional<BigDecimal> inverse = latestClose(to + from + ".FOREX", date);
        if (inverse.isPresent()) {
            BigDecimal rate = BigDecimal.ONE.divide(inverse.get(), RATE_SCALE, RoundingMode.HALF_UP);
            log.info("Fetched EODHD rate {} -> {} = {} for {} (inverted from {}{})", from, to, rate, date, to, from);
            return Optional.of(rate);
        }

        log.warn("EODHD has no rate for {} -> {} on or before {}", from, to, date);
        return Optional.empty();
    }

    /** The close of the latest bar dated on or before {@code date}, if positive. */
    private Optional<BigDecimal> latestClose(String ticker, LocalDate date) {
        List<EodBar> bars;
        try {
            bars = restClient.get()
                    .uri(properties.baseUrl() + "/eod/{ticker}?api_token={token}&fmt=json&from={from}&to={to}",
                            ticker, apiToken(), date.minusDays(LOOKBACK_DAYS), date)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<EodBar>>() {
                    });
        } catch (RuntimeException e) {
            // Broad on purpose: bad configuration (e.g. a malformed base URL)
            // must collapse to "unavailable" without the raw message, which
            // can embed the request URL and token, escaping to callers.
            log.warn("Failed to fetch EODHD forex data for {}: {}", ticker, sanitize(e.getMessage()));
            return Optional.empty();
        }

        if (bars == null) {
            return Optional.empty();
        }

        // Never trust the `to` bound alone: EODHD reinterprets parameters it
        // does not like rather than rejecting them.
        LocalDate latestDate = null;
        BigDecimal latestClose = null;
        for (EodBar bar : bars) {
            LocalDate barDate = parseDate(bar);
            if (barDate == null || barDate.isAfter(date)
                    || bar.close() == null || bar.close().signum() <= 0) {
                continue;
            }
            if (latestDate == null || barDate.isAfter(latestDate)) {
                latestDate = barDate;
                latestClose = bar.close();
            }
        }
        return Optional.ofNullable(latestClose);
    }

    private LocalDate parseDate(EodBar bar) {
        if (bar == null || bar.date() == null) {
            return null;
        }
        try {
            return LocalDate.parse(bar.date());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private String apiToken() {
        return properties.apiToken() == null ? "" : properties.apiToken();
    }

    /** Provider error messages can echo the request URL; keep the token out of logs. */
    private String sanitize(String message) {
        String token = apiToken();
        if (message == null || token.isBlank()) {
            return message;
        }
        return message.replace(token, "***");
    }
}
