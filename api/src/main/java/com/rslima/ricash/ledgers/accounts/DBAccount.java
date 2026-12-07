package com.rslima.ricash.ledgers.accounts;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;

/**
 * Row shape of the account-with-balance queries ({@code sql/accounts/find-by-id.sql},
 * {@code list-ledger-accounts.sql}, {@code sql/ledgers/find-ledger-accounts.sql},
 * {@code find-accounts-for-ledgers.sql}): an account with the balance of its
 * whole subtree.
 */
public record DBAccount(String id, String ledgerId, String parentAccountId, String slug, String name,
                        String description, String currency, String type, String status, BigDecimal balance,
                        Instant createdAt) {

    public Account toAccount() {
        return new Account(
                id,
                slug,
                name,
                description,
                currency,
                AccountType.valueOf(type),
                AccountStatus.valueOf(status),
                balance != null ? balance : BigDecimal.ZERO,
                createdAt,
                parentAccountId,
                new ArrayList<>());
    }
}
