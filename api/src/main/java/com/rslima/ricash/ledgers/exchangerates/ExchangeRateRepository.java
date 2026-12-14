package com.rslima.ricash.ledgers.exchangerates;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository for exchange rates. Provider rates (source EXTERNAL_API) are
 * shared by every user; manual rates belong to the user who entered them. The
 * methods taking a {@code userId} see the provider rates plus that user's own
 * manual rates.
 */
public interface ExchangeRateRepository {

    /**
     * The latest rate for the pair effective on or before {@code date} that the
     * user sees. On a day with both, the user's own manual rate wins over the
     * provider rate.
     */
    Optional<ExchangeRate> findRate(String userId, String fromCurrency, String toCurrency, LocalDate date);

    /**
     * Upserts a provider rate (source EXTERNAL_API, whatever the argument's
     * source). A rate stored for the same pair and day keeps its id and takes
     * the new value.
     *
     * @return the stored row
     */
    ExchangeRate saveExternal(ExchangeRate exchangeRate);

    /**
     * Upserts one user's manual rate (source MANUAL, whatever the argument's
     * source). A rate the user stored for the same pair and day keeps its id
     * and takes the new value.
     *
     * @return the stored row
     */
    ExchangeRate saveManual(String userId, ExchangeRate exchangeRate);

    /** The rates the user sees, newest first. */
    Page<ExchangeRate> findAll(String userId, Pageable pageable);

    /** A rate the user sees: a provider rate or one of their own manual rates. */
    Optional<ExchangeRate> findVisibleById(String userId, String id);

    /** Deletes a rate the user sees; a rate they do not see is left alone. */
    void deleteById(String userId, String id);

    /**
     * The pairs the daily sweep refreshes, one direction each: those that
     * transactions dated on or after {@code usedSince} converted, in any
     * ledger, and that have a provider rate (source EXTERNAL_API), in the
     * direction of their latest one. Pairs with only manual rates stay
     * user-managed.
     */
    List<CurrencyPair> findPairsToRefresh(LocalDate usedSince);

    /** Lists every provider rate (source EXTERNAL_API), ordered by pair and date. */
    List<ExchangeRate> findAllExternal();

    /** Every directed pair with at least one rate the user sees, ordered by pair. */
    List<CurrencyPair> findDistinctPairs(String userId);

    /**
     * One pair's rates in date order from {@code since} on (all of them when
     * null), one per day: the user's own manual rate where they entered one,
     * else the provider rate. For the exchange-rate chart.
     */
    List<ExchangeRate> findHistory(String userId, String fromCurrency, String toCurrency, LocalDate since);

    /**
     * Sets the rate of a stored provider rate; a manual rate's id updates
     * nothing.
     *
     * @return the number of rows updated (0 or 1)
     */
    int updateExternalRate(String id, BigDecimal rate);

    /**
     * Deletes {@code fromUserId}'s manual rates for a pair and day that
     * {@code toUserId} has a manual rate for too.
     *
     * @return the number of rates deleted
     */
    int deleteManualRatesShadowedBy(String fromUserId, String toUserId);

    /**
     * Gives every manual rate of {@code fromUserId} to {@code toUserId}. Run
     * {@link #deleteManualRatesShadowedBy} first: one manual rate per user,
     * pair and day.
     *
     * @return the number of rates moved
     */
    int transferManualRates(String fromUserId, String toUserId);
}
