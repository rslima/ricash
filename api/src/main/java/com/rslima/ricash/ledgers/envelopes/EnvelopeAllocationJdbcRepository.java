package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.rslima.ricash.ledgers.DateRanges.monthEnd;
import static com.rslima.ricash.ledgers.DateRanges.monthStart;

@RequiredArgsConstructor
@Slf4j
public class EnvelopeAllocationJdbcRepository implements EnvelopeAllocationRepository {
    private static final String FIND_BY_ENVELOPE_ID = SqlFiles.load("envelope-allocations/find-by-envelope-id.sql");
    private static final String FIND_BY_ENVELOPE_ID_AND_PERIOD = SqlFiles.load("envelope-allocations/find-by-envelope-id-and-period.sql");
    private static final String UPSERT = SqlFiles.load("envelope-allocations/upsert.sql");
    private static final String DELETE_BY_ENVELOPE_ID = SqlFiles.load("envelope-allocations/delete-by-envelope-id.sql");
    private static final String SUM_ALLOCATED_FOR_PERIOD = SqlFiles.load("envelope-allocations/sum-allocated-for-period.sql");
    private static final String FIND_MONTHLY_ACTIVITY_BY_LEDGER = SqlFiles.load("envelope-allocations/find-monthly-activity-by-ledger.sql");
    private static final String FIND_MONTHLY_ACTIVITY_BY_ENVELOPE = SqlFiles.load("envelope-allocations/find-monthly-activity-by-envelope.sql");
    private static final String CALCULATE_INCOME_FOR_PERIOD = SqlFiles.load("envelope-allocations/calculate-income-for-period.sql");

    private final JdbcClient jdbcClient;

    record DBEnvelopeAllocation(String id, String envelopeId, int periodYear, int periodMonth,
                                 BigDecimal allocatedAmount, String notes, Instant createdAt, Instant updatedAt) {
    }

    @Override
    public List<EnvelopeAllocation> findByEnvelopeId(String envelopeId) {
        return jdbcClient.sql(FIND_BY_ENVELOPE_ID)
                .param("envelopeId", envelopeId)
                .query(DBEnvelopeAllocation.class)
                .list()
                .stream()
                .map(this::toAllocation)
                .toList();
    }

    @Override
    public Optional<EnvelopeAllocation> findByEnvelopeIdAndPeriod(String envelopeId, int year, int month) {
        return jdbcClient.sql(FIND_BY_ENVELOPE_ID_AND_PERIOD)
                .param("envelopeId", envelopeId)
                .param("year", year)
                .param("month", month)
                .query(DBEnvelopeAllocation.class)
                .optional()
                .map(this::toAllocation);
    }

    @Override
    public EnvelopeAllocation upsert(String envelopeId, int year, int month, BigDecimal allocatedAmount, String notes,
                                     Instant now) {
        return toAllocation(jdbcClient.sql(UPSERT)
                .param("id", UuidCreator.getTimeOrderedEpoch().toString())
                .param("envelopeId", envelopeId)
                .param("year", year)
                .param("month", month)
                .param("allocatedAmount", allocatedAmount)
                .param("notes", notes)
                .param("now", Timestamp.from(now))
                .query(DBEnvelopeAllocation.class)
                .single());
    }

    @Override
    public void deleteByEnvelopeId(String envelopeId) {
        jdbcClient.sql(DELETE_BY_ENVELOPE_ID)
                .param("envelopeId", envelopeId)
                .update();
    }

    @Override
    public BigDecimal sumAllocatedForPeriod(String ledgerId, int year, int month) {
        var result = jdbcClient.sql(SUM_ALLOCATED_FOR_PERIOD)
                .param("ledgerId", ledgerId)
                .param("year", year)
                .param("month", month)
                .query(BigDecimal.class)
                .single();
        return result != null ? result : BigDecimal.ZERO;
    }

    @Override
    public List<MonthlyActivity> findMonthlyActivityByLedger(String ledgerId, int uptoYear, int uptoMonth) {
        return jdbcClient.sql(FIND_MONTHLY_ACTIVITY_BY_LEDGER)
                .param("ledgerId", ledgerId)
                .param("year", uptoYear)
                .param("month", uptoMonth)
                .query(MonthlyActivity.class)
                .list();
    }

    @Override
    public List<MonthlyActivity> findMonthlyActivityByEnvelope(String envelopeId, int uptoYear, int uptoMonth) {
        return jdbcClient.sql(FIND_MONTHLY_ACTIVITY_BY_ENVELOPE)
                .param("envelopeId", envelopeId)
                .param("year", uptoYear)
                .param("month", uptoMonth)
                .query(MonthlyActivity.class)
                .list();
    }

    @Override
    public BigDecimal calculateIncomeForPeriod(String ledgerId, int year, int month) {
        var result = jdbcClient.sql(CALCULATE_INCOME_FOR_PERIOD)
                .param("ledgerId", ledgerId)
                .param("periodStart", monthStart(year, month))
                .param("periodEnd", monthEnd(year, month))
                .query(BigDecimal.class)
                .single();
        return result != null ? result : BigDecimal.ZERO;
    }

    private EnvelopeAllocation toAllocation(DBEnvelopeAllocation db) {
        return new EnvelopeAllocation(
                db.id(),
                db.envelopeId(),
                db.periodYear(),
                db.periodMonth(),
                db.allocatedAmount(),
                db.notes(),
                db.createdAt(),
                db.updatedAt()
        );
    }
}
