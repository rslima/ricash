package com.rslima.ricash.ledgers.exchangerates;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Represents a currency exchange rate.
 *
 * @param id unique identifier
 * @param fromCurrency source currency code (e.g., "USD")
 * @param toCurrency target currency code (e.g., "BRL")
 * @param rate the conversion rate (how much toCurrency equals 1 unit of fromCurrency)
 * @param effectiveDate the date this rate is effective
 * @param source where this rate came from: {@link #EXTERNAL_API}, a provider
 *        rate shared by every user, or {@link #MANUAL}, a rate one user
 *        entered and only they see
 * @param createdAt when this rate was recorded
 */
public record ExchangeRate(
    String id,
    String fromCurrency,
    String toCurrency,
    BigDecimal rate,
    LocalDate effectiveDate,
    String source,
    Instant createdAt
) {
    public static final String MANUAL = "MANUAL";
    public static final String EXTERNAL_API = "EXTERNAL_API";

    public boolean isManual() {
        return MANUAL.equals(source);
    }
}
