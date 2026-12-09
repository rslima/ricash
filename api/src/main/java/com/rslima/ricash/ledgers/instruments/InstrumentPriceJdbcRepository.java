package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Date;
import java.sql.Types;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@RequiredArgsConstructor
public class InstrumentPriceJdbcRepository implements InstrumentPriceRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    @Override
    public Page<InstrumentPrice> findByInstrumentId(String instrumentId, Pageable pageable) {
        Long total = jdbcClient.sql(sqlFiles.load("instrument-prices/count-by-instrument-id.sql"))
            .param("instrumentId", instrumentId)
            .query(Long.class)
            .single();

        List<InstrumentPrice> prices = jdbcClient.sql(sqlFiles.load("instrument-prices/find-by-instrument-id.sql"))
            .param("instrumentId", instrumentId)
            .param("limit", pageable.getPageSize())
            .param("offset", pageable.getOffset())
            .query(this::mapRow)
            .list();

        return new PageImpl<>(prices, pageable, total);
    }

    @Override
    public Page<InstrumentPrice> findByLedgerId(String ledgerId, Pageable pageable) {
        Long total = jdbcClient.sql(sqlFiles.load("instrument-prices/count-by-ledger-id.sql"))
            .param("ledgerId", ledgerId)
            .query(Long.class)
            .single();

        List<InstrumentPrice> prices = jdbcClient.sql(sqlFiles.load("instrument-prices/find-by-ledger-id.sql"))
            .param("ledgerId", ledgerId)
            .param("limit", pageable.getPageSize())
            .param("offset", pageable.getOffset())
            .query(this::mapRow)
            .list();

        return new PageImpl<>(prices, pageable, total);
    }

    @Override
    public List<InstrumentPrice> findLatestPricesByLedgerId(String ledgerId) {
        return jdbcClient.sql(sqlFiles.load("instrument-prices/find-latest-prices-by-ledger-id.sql"))
            .param("ledgerId", ledgerId)
            .query(this::mapRow)
            .list();
    }

    @Override
    public List<InstrumentPrice> findAllByInstrumentId(String ledgerId, String instrumentId) {
        return jdbcClient.sql(sqlFiles.load("instrument-prices/find-all-by-instrument-id.sql"))
            .param("ledgerId", ledgerId)
            .param("instrumentId", instrumentId)
            .query(this::mapRow)
            .list();
    }

    @Override
    public List<InstrumentPrice> findHistory(String ledgerId, String instrumentId, LocalDate since) {
        return jdbcClient.sql(sqlFiles.load("instrument-prices/find-history.sql"))
            .param("ledgerId", ledgerId)
            .param("instrumentId", instrumentId)
            .param("since", since == null ? null : Date.valueOf(since), Types.DATE)
            .query(this::mapRow)
            .list();
    }

    @Override
    public InstrumentPrice save(InstrumentPrice price) {
        final var id = price.id() != null ? price.id() : UuidCreator.getTimeOrderedEpoch().toString();
        final var createdAt = price.createdAt() != null ? price.createdAt() : Instant.now();

        return jdbcClient.sql(sqlFiles.load("instrument-prices/save.sql"))
            .param("id", id)
            .param("instrumentId", price.instrumentId())
            .param("price", price.price())
            .param("effectiveDate", Date.valueOf(price.effectiveDate()))
            .param("source", price.source())
            .param("createdAt", Timestamp.from(createdAt))
            .query(this::mapRow)
            .single();
    }

    @Override
    public int deleteById(String ledgerId, String id) {
        return jdbcClient.sql(sqlFiles.load("instrument-prices/delete-by-id.sql"))
            .param("id", id)
            .param("ledgerId", ledgerId)
            .update();
    }

    private InstrumentPrice mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new InstrumentPrice(
            rs.getString("id"),
            rs.getString("instrument_id"),
            rs.getBigDecimal("price"),
            rs.getDate("effective_date").toLocalDate(),
            rs.getString("source"),
            rs.getTimestamp("created_at").toInstant()
        );
    }
}
