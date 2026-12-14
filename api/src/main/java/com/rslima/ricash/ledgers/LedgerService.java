package com.rslima.ricash.ledgers;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

public interface LedgerService {
    Page<Ledger> listUserLedgers(String userId, Pageable pageRequest);
    Optional<Ledger> findBySlug(String userId, String slug);
    Ledger create(String userId, CreateLedgerRequest request);
    Ledger update(String userId, String slug, UpdateLedgerRequest request);

    /** Deletes the ledger and everything in it. */
    void delete(String userId, String slug);

    /** Deletes every ledger the user owns, with everything in them; returns how many. */
    int deleteAllOwnedBy(String userId);

    /**
     * Gives every ledger {@code fromUserId} owns, with everything in it, to
     * {@code toUserId}. A ledger whose slug {@code toUserId} already uses gets
     * a numbered one ({@code main} becomes {@code main-1}); names stay.
     *
     * @return how many ledgers moved
     */
    int transferAllOwnedBy(String fromUserId, String toUserId);
}
