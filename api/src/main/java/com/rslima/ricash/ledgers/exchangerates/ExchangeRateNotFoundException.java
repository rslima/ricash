package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.exceptions.EntityNotFoundException;

/** Thrown when a rate does not exist or is another user's manual rate. */
public class ExchangeRateNotFoundException extends EntityNotFoundException {
    public ExchangeRateNotFoundException(String id) {
        super("Exchange rate not found: " + id);
    }
}
