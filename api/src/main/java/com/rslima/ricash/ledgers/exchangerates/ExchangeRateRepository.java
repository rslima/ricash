package com.rslima.ricash.ledgers.exchangerates;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository for managing exchange rates.
 */
public interface ExchangeRateRepository {

    /**
     * Finds the exchange rate for a specific currency pair on a given date.
     * If no exact date match is found, returns the most recent rate before that date.
     *
     * @param fromCurrency source currency code
     * @param toCurrency target currency code
     * @param date the effective date
     * @return the exchange rate if found
     */
    Optional<ExchangeRate> findRate(String fromCurrency, String toCurrency, LocalDate date);

    /**
     * Saves a new exchange rate.
     *
     * @param exchangeRate the rate to save
     * @return the saved rate
     */
    ExchangeRate save(ExchangeRate exchangeRate);

    /**
     * Finds all exchange rates with pagination.
     *
     * @param pageable pagination information
     * @return page of exchange rates
     */
    Page<ExchangeRate> findAll(Pageable pageable);

    /**
     * Deletes an exchange rate by ID.
     *
     * @param id the exchange rate ID
     */
    void deleteById(String id);

    /**
     * Lists every distinct directed currency pair with at least one
     * externally fetched rate (source EXTERNAL_API) — the pairs the provider
     * has served so far. Pairs with only MANUAL rows stay user-managed and
     * are not returned.
     */
    List<CurrencyPair> findDistinctExternalPairs();

    /**
     * Lists every externally fetched rate (source EXTERNAL_API), ordered by
     * pair and date. MANUAL rates are not returned.
     */
    List<ExchangeRate> findAllExternal();

    /** Every directed pair with at least one stored rate, whatever its source, ordered by pair. */
    List<CurrencyPair> findDistinctPairs();

    /**
     * One pair's rates in date order from {@code since} on (all of them when
     * null); for the exchange-rate chart.
     */
    List<ExchangeRate> findHistory(String fromCurrency, String toCurrency, LocalDate since);

    /**
     * Sets the rate of a stored external rate, only while its source is still
     * EXTERNAL_API, so a rate the user has since replaced by hand is kept.
     *
     * @return the number of rows updated (0 or 1)
     */
    int updateExternalRate(String id, BigDecimal rate);
}
