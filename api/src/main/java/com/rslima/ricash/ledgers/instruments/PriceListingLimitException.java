package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.exceptions.ConflictException;

/**
 * The user's active instruments already fetch prices for as many ISIN/currency
 * listings as {@code ricash.instrument-prices.listings-per-user} allows, and
 * this write would add another. Every listing costs EODHD calls each day, from
 * a quota all users share.
 */
public class PriceListingLimitException extends ConflictException {
    public PriceListingLimitException(int limit) {
        super(("Your active instruments already fetch prices for %d ISINs, the most allowed (an ISIN in one currency "
                + "counts once, however many ledgers hold it). Mark one of them inactive or remove its ISIN, or "
                + "leave the ISIN out here and enter this instrument's prices yourself.").formatted(limit));
    }
}
