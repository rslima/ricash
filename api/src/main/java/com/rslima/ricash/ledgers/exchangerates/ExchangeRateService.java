package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.ledgers.MonetaryAmount;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Service for managing currency exchange rates and conversions.
 */
public interface ExchangeRateService {

    /**
     * Gets the exchange rate for converting from one currency to another on a specific date.
     * If no rate is found for the exact pair, attempts to find the inverse rate.
     *
     * @param fromCurrency source currency code
     * @param toCurrency target currency code
     * @param date the date for which to get the rate
     * @return the exchange rate if available
     */
    Optional<BigDecimal> getRate(String fromCurrency, String toCurrency, LocalDate date);

    /**
     * Converts a monetary amount from one currency to another using the rate for the given date.
     *
     * @param amount the amount to convert
     * @param toCurrency target currency code
     * @param date the date for which to use the exchange rate
     * @return the converted amount, or empty if no rate is available
     */
    Optional<MonetaryAmount> convert(MonetaryAmount amount, String toCurrency, LocalDate date);

    /**
     * Saves or updates an exchange rate.
     *
     * @param fromCurrency source currency code
     * @param toCurrency target currency code
     * @param rate the conversion rate
     * @param effectiveDate the date this rate becomes effective
     * @param source the source of this rate (e.g., "API", "MANUAL")
     * @return the saved exchange rate
     */
    ExchangeRate saveRate(String fromCurrency, String toCurrency, BigDecimal rate, LocalDate effectiveDate, String source);

    /**
     * Saves a user-entered rate (source "MANUAL"), normalizing currency codes
     * and validating the pair and value.
     */
    ExchangeRate saveManualRate(String fromCurrency, String toCurrency, BigDecimal rate, LocalDate effectiveDate);

    /** Every directed pair with at least one stored rate, for the chart's pair picker. */
    List<CurrencyPair> listPairs();

    /**
     * One pair's rates in date order from {@code since} on (all of them when
     * null), for the exchange-rate chart. Currency codes are matched
     * case-insensitively.
     */
    List<ExchangeRate> history(String fromCurrency, String toCurrency, LocalDate since);

    /** Lists all stored rates, newest first. */
    Page<ExchangeRate> listRates(Pageable pageable);

    /** Deletes a stored rate. */
    void deleteRate(String id);

    /**
     * Force-fetches the exchange rate from the external provider, ignoring any
     * value already cached in the database, and persists (upserts) the result.
     * Used by the "fetch from external API" action in the UI.
     *
     * @param fromCurrency source currency code
     * @param toCurrency target currency code
     * @param date the date for which to fetch the rate
     * @return the saved rate, or empty if the external provider had no rate
     */
    Optional<ExchangeRate> refreshRate(String fromCurrency, String toCurrency, LocalDate date);

    /**
     * Refreshes today's external rate for every distinct currency pair already
     * stored in exchange_rates, continuing past per-pair failures. Used by the
     * scheduled daily refresh.
     *
     * @return the number of pairs successfully refreshed
     */
    int refreshAllKnownRates();

    /**
     * Re-fetches every stored provider rate (source EXTERNAL_API) from the
     * external provider, one request per currency pair over all its dates,
     * and overwrites the rates whose value changed. MANUAL rates are never
     * touched, including one the user enters while the re-fetch runs.
     */
    StoredRatesRefetch refetchStoredRates();
}
