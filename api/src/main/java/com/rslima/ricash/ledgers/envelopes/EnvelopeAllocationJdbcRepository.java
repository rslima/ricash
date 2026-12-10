package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.ledgers.DateRanges;
import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RequiredArgsConstructor
public class EnvelopeAllocationJdbcRepository implements EnvelopeAllocationRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;
    private final DateRanges dateRanges;

    record DBEnvelopeAllocation(String id, String envelopeId, int periodYear, int periodMonth,
                                 BigDecimal allocatedAmount, String notes, Instant createdAt, Instant updatedAt) {
    }

    @Override
    public List<EnvelopeAllocation> findByEnvelopeId(String envelopeId) {
        return jdbcClient.sql(sqlFiles.load("envelope-allocations/find-by-envelope-id.sql"))
                .param("envelopeId", envelopeId)
                .query(DBEnvelopeAllocation.class)
                .list()
                .stream()
                .map(this::toAllocation)
                .toList();
    }

    @Override
    public Optional<EnvelopeAllocation> findByEnvelopeIdAndPeriod(String envelopeId, int year, int month) {
        return jdbcClient.sql(sqlFiles.load("envelope-allocations/find-by-envelope-id-and-period.sql"))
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
        return toAllocation(jdbcClient.sql(sqlFiles.load("envelope-allocations/upsert.sql"))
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
        jdbcClient.sql(sqlFiles.load("envelope-allocations/delete-by-envelope-id.sql"))
                .param("envelopeId", envelopeId)
                .update();
    }

    @Override
    public Map<String, BigDecimal> sumAllocatedForPeriod(String ledgerId, int year, int month) {
        return toCurrencyMap(jdbcClient.sql(sqlFiles.load("envelope-allocations/sum-allocated-for-period.sql"))
                .param("ledgerId", ledgerId)
                .param("year", year)
                .param("month", month)
                .query(CurrencyTotal.class)
                .list());
    }

    @Override
    public List<MonthlyActivity> findMonthlyActivityByLedger(String ledgerId, int uptoYear, int uptoMonth) {
        return jdbcClient.sql(sqlFiles.load("envelope-allocations/find-monthly-activity-by-ledger.sql"))
                .param("ledgerId", ledgerId)
                .param("year", uptoYear)
                .param("month", uptoMonth)
                .query(MonthlyActivity.class)
                .list();
    }

    @Override
    public List<MonthlyActivity> findMonthlyActivityByEnvelope(String envelopeId, int uptoYear, int uptoMonth) {
        return jdbcClient.sql(sqlFiles.load("envelope-allocations/find-monthly-activity-by-envelope.sql"))
                .param("envelopeId", envelopeId)
                .param("year", uptoYear)
                .param("month", uptoMonth)
                .query(MonthlyActivity.class)
                .list();
    }

    @Override
    public Map<String, BigDecimal> calculateIncomeForPeriod(String ledgerId, int year, int month) {
        return toCurrencyMap(jdbcClient.sql(sqlFiles.load("envelope-allocations/calculate-income-for-period.sql"))
                .param("ledgerId", ledgerId)
                .param("periodStart", dateRanges.monthStart(year, month))
                .param("periodEnd", dateRanges.monthEnd(year, month))
                .query(CurrencyTotal.class)
                .list());
    }

    private record CurrencyTotal(String currency, BigDecimal total) {
    }

    private static Map<String, BigDecimal> toCurrencyMap(List<CurrencyTotal> rows) {
        return rows.stream().collect(Collectors.toMap(CurrencyTotal::currency, CurrencyTotal::total));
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
