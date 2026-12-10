package com.rslima.ricash.ledgers.accounts;

import com.rslima.ricash.exceptions.ConflictException;

/**
 * An account's entries are converted into its currency, and its balances and
 * monthly summaries are kept in it, so the currency stays once it has entries.
 */
public class AccountCurrencyLockedException extends ConflictException {
    public AccountCurrencyLockedException(String accountId) {
        super("Cannot change the currency of account " + accountId + " because it has transactions");
    }
}
