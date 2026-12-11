package com.rslima.ricash.ledgers.instruments;

/**
 * An ISIN quoted in one currency: what one EODHD price fetch covers. The daily
 * refresh fetches each listing once, however many instruments share it.
 *
 * @param isin the ISIN, uppercase
 * @param currency the quote currency, uppercase
 */
public record PriceListing(String isin, String currency) {
}
