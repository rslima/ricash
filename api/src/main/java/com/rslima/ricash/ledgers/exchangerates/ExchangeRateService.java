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
 *
 * <p>Provider rates (source EXTERNAL_API) are shared market data. Manual rates
 * belong to the user who entered them: a user's lookups, lists and charts see
 * the provider rates plus their own manual rates, never another user's.
 */
public interface ExchangeRateService {

    /**
     * Gets the rate for converting from one currency to another on a date, for
     * the given user: the latest rate on or before the date among the provider
     * rates and the user's manual rates, stored in either direction (an
     * inverse rate is inverted; on the same day the user's own rate wins, then
     * the direct one). When there is none, or it is a provider rate more than
     * a few days older than the date (its pair left the daily refresh), the
     * provider is asked, within the lookup budget, for the pair's last year up
     * to the date, all of it stored as shared provider rates; when that brings
     * nothing, a stale stored rate is still used.
     *
     * @return the exchange rate if available
     */
    Optional<BigDecimal> getRate(String userId, String fromCurrency, String toCurrency, LocalDate date);

    /**
     * Converts a monetary amount from one currency to another using the user's
     * rate for the given date (see {@link #getRate}).
     *
     * @return the converted amount, or empty if no rate is available
     */
    Optional<MonetaryAmount> convert(String userId, MonetaryAmount amount, String toCurrency, LocalDate date);

    /**
     * Saves one user's manual rate, normalizing currency codes and validating
     * the pair and value. A rate the user already entered for the pair and day
     * is replaced. Only that user sees it.
     */
    ExchangeRate saveManualRate(String userId, String fromCurrency, String toCurrency, BigDecimal rate, LocalDate effectiveDate);

    /** Every directed pair with at least one rate the user sees, for the chart's pair picker. */
    List<CurrencyPair> listPairs(String userId);

    /**
     * One pair's rates in date order from {@code since} on (all of them when
     * null), one per day, for the exchange-rate chart. Currency codes are
     * matched case-insensitively.
     */
    List<ExchangeRate> history(String userId, String fromCurrency, String toCurrency, LocalDate since);

    /** Lists the rates the user sees, newest first. */
    Page<ExchangeRate> listRates(String userId, Pageable pageable);

    /**
     * Deletes a rate: one of the user's own manual rates, or, for an admin, a
     * provider rate.
     *
     * @throws ExchangeRateNotFoundException when the user does not see the rate
     * @throws org.springframework.security.access.AccessDeniedException when a
     *         user without the admin role deletes a provider rate
     */
    void deleteRate(String userId, boolean admin, String id);

    /**
     * Force-fetches the exchange rate from the external provider, ignoring any
     * value already stored, and upserts the result as a provider rate. Users'
     * manual rates for that day are left alone. Backs the admin-only
     * "fetch from external API" action.
     *
     * @return the saved rate, or empty if the external provider had no rate
     */
    Optional<ExchangeRate> refreshRate(String fromCurrency, String toCurrency, LocalDate date);

    /**
     * Refreshes today's provider rate for every pair in use (one that recent
     * transactions converted and that has provider rates), one direction per
     * pair, and replaces yesterday's with that day's final close (the previous
     * run stored it before the day ended), in one provider request per pair.
     * Continues past per-pair failures. Used by the scheduled daily refresh.
     *
     * @return the number of pairs successfully refreshed
     */
    int refreshAllKnownRates();

    /**
     * Re-fetches every stored provider rate (source EXTERNAL_API) from the
     * external provider, one request per currency pair over all its dates,
     * and overwrites the rates whose value changed. Manual rates are never
     * touched.
     */
    StoredRatesRefetch refetchStoredRates();

    /**
     * Gives every manual rate of {@code fromUserId} to {@code toUserId}. Where
     * both have one for the same pair and day, {@code toUserId}'s stays and the
     * other is deleted. {@code toUserId} must have a user row.
     */
    ManualRatesTransfer transferManualRates(String fromUserId, String toUserId);
}
