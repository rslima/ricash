package com.rslima.ricash.ledgers.accounts;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface AccountService {
    Page<Account> listLedgerAccounts(String userId, String ledgerSlug, Pageable pageRequest);

    Optional<Account> find(String userId, String ledgerSlug, String accountId);

    Account create(String userId, String ledgerSlug, CreateAccountRequest request);

    Account update(String userId, String ledgerSlug, String accountId, UpdateAccountRequest request);

    void delete(String userId, String ledgerSlug, String accountId);

    /**
     * Copies the account tree of another of the user's ledgers into this one,
     * without transactions or balances. Merges: an account whose name already
     * exists (case-insensitively) under the same parent is kept as it is and
     * its source children are copied under it.
     *
     * @return the accounts created, parents before children
     */
    List<Account> copyAccounts(String userId, String ledgerSlug, String sourceLedgerSlug);

    BalanceSummary getBalanceSummary(String userId, String ledgerSlug);
}
