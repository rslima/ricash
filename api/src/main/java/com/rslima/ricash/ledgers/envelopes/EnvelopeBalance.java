package com.rslima.ricash.ledgers.envelopes;

import java.math.BigDecimal;

/**
 * An envelope's budget for one month, in the envelope's currency: allocations
 * are in it, and spending counts in it (V18).
 */
public record EnvelopeBalance(
    String envelopeId,
    String currency,
    int periodYear,
    int periodMonth,
    BigDecimal rollover,
    BigDecimal allocated,
    BigDecimal spent,
    BigDecimal available
) {
}
