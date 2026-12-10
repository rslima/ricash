package com.rslima.ricash.ledgers.envelopes;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;

public interface EnvelopeService {
    Page<Envelope> listLedgerEnvelopes(String userId, String ledgerSlug, Pageable pageRequest);

    Optional<Envelope> find(String userId, String ledgerSlug, String envelopeId);

    Envelope create(String userId, String ledgerSlug, CreateEnvelopeRequest request);

    Envelope update(String userId, String ledgerSlug, String envelopeId, UpdateEnvelopeRequest request);

    void delete(String userId, String ledgerSlug, String envelopeId);

    /**
     * Copies the envelope tree of another of the user's ledgers into this one,
     * merging by name under the same parent like the account copy. Allocations
     * are not copied. Each source account-to-envelope link is re-created for
     * the account at the same tree path in this ledger, unless that account
     * is already linked here.
     *
     * @return the envelopes created, parents before children
     */
    List<Envelope> copyEnvelopes(String userId, String ledgerSlug, String sourceLedgerSlug);

    EnvelopeAllocation allocate(String userId, String ledgerSlug, String envelopeId, AllocateEnvelopeRequest request);

    EnvelopeBalance getBalance(String userId, String ledgerSlug, String envelopeId, int year, int month);

    List<EnvelopeBalance> getBudgetSummary(String userId, String ledgerSlug, int year, int month);

    List<String> getEnvelopeAccounts(String userId, String ledgerSlug, String envelopeId);

    void setEnvelopeAccounts(String userId, String ledgerSlug, String envelopeId, List<String> accountIds);

    Map<String, String> getAllEnvelopeMappings(String userId, String ledgerSlug);

    /**
     * Income minus allocations for the month, per currency: income in its
     * account's currency, allocations in their envelope's. The ledger's
     * currency comes first and is always present; every other currency with
     * income or allocations that month follows, alphabetically.
     */
    SequencedMap<String, BigDecimal> getToBeBudgeted(String userId, String ledgerSlug, int year, int month);
}
