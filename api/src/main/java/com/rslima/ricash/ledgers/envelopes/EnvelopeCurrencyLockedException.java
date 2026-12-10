package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.exceptions.ConflictException;

/**
 * An envelope's allocations and spending are in its currency, so the currency
 * stays once it has either.
 */
public class EnvelopeCurrencyLockedException extends ConflictException {
    public EnvelopeCurrencyLockedException(String envelopeId) {
        super("Cannot change the currency of an envelope that has allocations or transactions: " + envelopeId);
    }
}
