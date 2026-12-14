package com.rslima.ricash.ledgers;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LedgerRepository {
    Page<Ledger> listUserLedgers(String userId, Pageable pageRequest);

    /** The full ledger with its account forest and balances. */
    Optional<Ledger> findBySlug(String userId, String slug);

    /** Single-row lookup for ownership checks; no accounts, no balances. */
    Optional<LedgerRef> findRefBySlug(String userId, String slug);

    Ledger create(Ledger ledger);

    Ledger update(String userId, String slug, String name, String description);

    boolean existsBySlug(String userId, String slug);

    /** Ids of every ledger the user owns. */
    List<String> findIdsByUser(String userId);

    /** Every ledger the user owns, as refs, in slug order. */
    List<LedgerRef> findRefsByUser(String userId);

    /**
     * Gives the ledger {@code fromUserId} owns to {@code toUserId}, under
     * {@code slug}; everything in it follows (it hangs off the ledger id).
     *
     * @return the number of ledgers moved (0 or 1)
     */
    int transfer(String ledgerId, String fromUserId, String toUserId, String slug);

    /**
     * Deletes the given ledgers and everything in them: transactions and their
     * entries, envelopes with their allocations and account mappings,
     * instruments with their prices, accounts, and the trigger-maintained
     * summaries. One statement per table across all the ledgers, so references
     * between them do not get in the way. Must run inside a transaction: a
     * reference from a ledger outside the set fails a later statement.
     */
    void deleteAll(Collection<String> ledgerIds);
}
