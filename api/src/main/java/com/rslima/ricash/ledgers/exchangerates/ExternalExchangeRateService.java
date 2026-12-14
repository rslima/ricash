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
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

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
        return Optional.ofNullable(fetchRates(fromCurrency, toCurrency, List.of(date)).get(date));
    }

    /**
     * Fetches one pair's rates for several dates with a single request over
     * their whole range (two when only the inverse pair has data). Each date
     * gets the close of the latest bar on or before it, at most
     * {@link #LOOKBACK_DAYS} earlier.
     *
     * @return the rate per date; dates without a close in their lookback
     *         window are absent, and the map is empty when no token is
     *         configured or the provider is unavailable
     */
    public Map<LocalDate, BigDecimal> fetchRates(String fromCurrency, String toCurrency, Collection<LocalDate> dates) {
        final String from = fromCurrency.toUpperCase(Locale.ROOT);
        final String to = toCurrency.toUpperCase(Locale.ROOT);
        if (dates.isEmpty()) {
            return Map.of();
        }
        final LocalDate first = Collections.min(dates);
        final LocalDate last = Collections.max(dates);

        final RateHistory history = fetchHistory(from, to, first, last);
        Map<LocalDate, BigDecimal> rates = new TreeMap<>();
        for (LocalDate date : dates) {
            history.rateOn(from, date).ifPresent(rate -> rates.put(date, rate));
        }
        if (history.isEmpty()) {
            return rates;
        }
        final boolean inverted = !history.fromCurrency().equals(from);
        if (dates.size() == 1 && rates.size() == 1) {
            log.info("Fetched EODHD rate {} -> {} = {} for {}{}", from, to, rates.get(first), first,
                    inverted ? " (inverted from " + to + from + ")" : "");
        } else {
            log.info("Fetched EODHD rates {} -> {} for {} of {} date(s) between {} and {}{}", from, to,
                    rates.size(), dates.size(), first, last, inverted ? " (inverted from " + to + from + ")" : "");
        }
        return rates;
    }

    /**
     * Fetches one pair's closes from {@link #LOOKBACK_DAYS} before
     * {@code first} through {@code last} with a single request, or two when
     * only the inverse pair has data. The closes stay in the direction of the
     * ticker that answered, which {@link RateHistory#fromCurrency()} names:
     * storing them that way keeps their precision (an inverted close rounds
     * to six decimals of a small number).
     *
     * @return the closes by bar date; empty when no token is configured, the
     *         provider is unavailable, or neither direction has a bar
     */
    public RateHistory fetchHistory(String fromCurrency, String toCurrency, LocalDate first, LocalDate last) {
        final String from = fromCurrency.toUpperCase(Locale.ROOT);
        final String to = toCurrency.toUpperCase(Locale.ROOT);

        if (apiToken().isBlank()) {
            log.warn("No EODHD API token configured (ricash.exchange-rates.api-token); skipping rate fetch {} -> {}",
                    from, to);
            return RateHistory.empty(from, to);
        }

        NavigableMap<LocalDate, BigDecimal> closes = closes(from + to + ".FOREX", first, last);
        if (!closes.isEmpty()) {
            return new RateHistory(from, to, closes);
        }
        closes = closes(to + from + ".FOREX", first, last);
        if (!closes.isEmpty()) {
            return new RateHistory(to, from, closes);
        }
        log.warn("EODHD has no rate for {} -> {} between {} and {}", from, to, first.minusDays(LOOKBACK_DAYS), last);
        return RateHistory.empty(from, to);
    }

    /**
     * One pair's closes by bar date, in the direction of the ticker that
     * answered ({@code fromCurrency} to {@code toCurrency}).
     */
    public record RateHistory(String fromCurrency, String toCurrency, NavigableMap<LocalDate, BigDecimal> closes) {

        static RateHistory empty(String fromCurrency, String toCurrency) {
            return new RateHistory(fromCurrency, toCurrency, new TreeMap<>());
        }

        public boolean isEmpty() {
            return closes.isEmpty();
        }

        /**
         * The rate converting one unit of {@code currency} (either side of the
         * pair) on {@code date}: the close of the latest bar on or before it,
         * at most {@link #LOOKBACK_DAYS} earlier, inverted when the history
         * runs the other way.
         */
        public Optional<BigDecimal> rateOn(String currency, LocalDate date) {
            Map.Entry<LocalDate, BigDecimal> bar = closes.floorEntry(date);
            if (bar == null || bar.getKey().isBefore(date.minusDays(LOOKBACK_DAYS))) {
                return Optional.empty();
            }
            return Optional.of(currency.equals(fromCurrency)
                    ? bar.getValue().setScale(RATE_SCALE, RoundingMode.HALF_UP)
                    : BigDecimal.ONE.divide(bar.getValue(), RATE_SCALE, RoundingMode.HALF_UP));
        }
    }

    /**
     * The positive closes of one ticker's bars dated from {@link #LOOKBACK_DAYS}
     * before {@code first} through {@code last}, by date.
     */
    private NavigableMap<LocalDate, BigDecimal> closes(String ticker, LocalDate first, LocalDate last) {
        List<EodBar> bars;
        try {
            bars = restClient.get()
                    .uri(properties.baseUrl() + "/eod/{ticker}?api_token={token}&fmt=json&from={from}&to={to}",
                            ticker, apiToken(), first.minusDays(LOOKBACK_DAYS), last)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<EodBar>>() {
                    });
        } catch (RuntimeException e) {
            // Broad on purpose: bad configuration (e.g. a malformed base URL)
            // must collapse to "unavailable" without the raw message, which
            // can embed the request URL and token, escaping to callers.
            log.warn("Failed to fetch EODHD forex data for {}: {}", ticker, sanitize(e.getMessage()));
            return new TreeMap<>();
        }

        NavigableMap<LocalDate, BigDecimal> closes = new TreeMap<>();
        if (bars == null) {
            return closes;
        }
        // Never trust the `to` bound alone: EODHD reinterprets parameters it
        // does not like rather than rejecting them.
        for (EodBar bar : bars) {
            LocalDate barDate = parseDate(bar);
            if (barDate == null || barDate.isAfter(last)
                    || bar.close() == null || bar.close().signum() <= 0) {
                continue;
            }
            closes.put(barDate, bar.close());
        }
        return closes;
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
