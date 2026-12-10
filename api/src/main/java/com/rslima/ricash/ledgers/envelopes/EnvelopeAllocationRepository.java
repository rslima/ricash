package com.rslima.ricash.ledgers.envelopes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface EnvelopeAllocationRepository {

    /**
     * One envelope-month of budget activity: the allocated amount and the
     * spent total, both in the envelope's currency (V18). "Spent" nets the
     * tagged entries by envelope type (V19): debits minus credits for an
     * EXPENSE envelope, credits minus debits (received) for an INCOME one.
     */
    record MonthlyActivity(String envelopeId, int periodYear, int periodMonth,
                           BigDecimal allocated, BigDecimal spent) {
    }

    List<EnvelopeAllocation> findByEnvelopeId(String envelopeId);

    Optional<EnvelopeAllocation> findByEnvelopeIdAndPeriod(String envelopeId, int year, int month);

    /**
     * Creates or replaces the envelope's allocation for the period in one
     * atomic statement, so concurrent calls for the same period never fail on
     * its unique key. {@code now} becomes {@code updated_at}, and
     * {@code created_at} too when the allocation is new; callers take it from
     * the injected {@code Clock}.
     */
    EnvelopeAllocation upsert(String envelopeId, int year, int month, BigDecimal allocatedAmount, String notes,
                              Instant now);

    void deleteByEnvelopeId(String envelopeId);

    /** The month's allocations by envelope currency. */
    Map<String, BigDecimal> sumAllocatedForPeriod(String ledgerId, int year, int month);

    /** The month's income (CREDIT entries to INCOME accounts) by the account's currency. */
    Map<String, BigDecimal> calculateIncomeForPeriod(String ledgerId, int year, int month);

    /**
     * All envelope-months with an allocation or spending for every envelope of
     * the ledger, from 2020-01 (the historical rollover floor) up to and
     * including the given period. One query - this is what makes budget
     * balances O(1) queries instead of two per envelope-month.
     */
    List<MonthlyActivity> findMonthlyActivityByLedger(String ledgerId, int uptoYear, int uptoMonth);

    /** Same as {@link #findMonthlyActivityByLedger} but for a single envelope. */
    List<MonthlyActivity> findMonthlyActivityByEnvelope(String envelopeId, int uptoYear, int uptoMonth);
}
