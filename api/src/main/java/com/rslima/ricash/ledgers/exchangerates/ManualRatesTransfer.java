package com.rslima.ricash.ledgers.exchangerates;

/**
 * The outcome of giving one user's manual rates to another.
 *
 * @param moved   rates now owned by the receiving user
 * @param dropped rates deleted because the receiving user had one for the same pair and day
 */
public record ManualRatesTransfer(int moved, int dropped) {
}
