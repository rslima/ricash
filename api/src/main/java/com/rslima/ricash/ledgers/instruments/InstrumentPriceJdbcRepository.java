package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@RequiredArgsConstructor
@Slf4j
public class InstrumentPriceJdbcRepository implements InstrumentPriceRepository {

    private static final String COUNT_BY_INSTRUMENT_ID = SqlFiles.load("instrument-prices/count-by-instrument-id.sql");
    private static final String FIND_BY_INSTRUMENT_ID = SqlFiles.load("instrument-prices/find-by-instrument-id.sql");
    private static final String COUNT_BY_LEDGER_ID = SqlFiles.load("instrument-prices/count-by-ledger-id.sql");
    private static final String FIND_BY_LEDGER_ID = SqlFiles.load("instrument-prices/find-by-ledger-id.sql");
    private static final String FIND_LATEST_PRICES_BY_LEDGER_ID = SqlFiles.load("instrument-prices/find-latest-prices-by-ledger-id.sql");
    private static final String SAVE = SqlFiles.load("instrument-prices/save.sql");
    private static final String DELETE_BY_ID = SqlFiles.load("instrument-prices/delete-by-id.sql");

    private final JdbcClient jdbcClient;

    @Override
    public Page<InstrumentPrice> findByInstrumentId(String instrumentId, Pageable pageable) {
        log.debug("Finding prices for instrument {} with pagination", instrumentId);

        Long total = jdbcClient.sql(COUNT_BY_INSTRUMENT_ID)
            .param("instrumentId", instrumentId)
            .query(Long.class)
            .single();

        List<InstrumentPrice> prices = jdbcClient.sql(FIND_BY_INSTRUMENT_ID)
            .param("instrumentId", instrumentId)
            .param("limit", pageable.getPageSize())
            .param("offset", pageable.getOffset())
            .query(this::mapRow)
            .list();

        return new PageImpl<>(prices, pageable, total);
    }

    @Override
    public Page<InstrumentPrice> findByLedgerId(String ledgerId, Pageable pageable) {
        log.debug("Finding prices for ledger {} with pagination", ledgerId);

        Long total = jdbcClient.sql(COUNT_BY_LEDGER_ID)
            .param("ledgerId", ledgerId)
            .query(Long.class)
            .single();

        List<InstrumentPrice> prices = jdbcClient.sql(FIND_BY_LEDGER_ID)
            .param("ledgerId", ledgerId)
            .param("limit", pageable.getPageSize())
            .param("offset", pageable.getOffset())
            .query(this::mapRow)
            .list();

        return new PageImpl<>(prices, pageable, total);
    }

    @Override
    public List<InstrumentPrice> findLatestPricesByLedgerId(String ledgerId) {
        log.debug("Finding latest prices for ledger {}", ledgerId);

        return jdbcClient.sql(FIND_LATEST_PRICES_BY_LEDGER_ID)
            .param("ledgerId", ledgerId)
            .query(this::mapRow)
            .list();
    }

    @Override
    public InstrumentPrice save(InstrumentPrice price) {
        log.debug("Saving price for instrument {} on date {}", price.instrumentId(), price.effectiveDate());

        final var id = price.id() != null ? price.id() : UuidCreator.getTimeOrderedEpoch().toString();
        final var createdAt = price.createdAt() != null ? price.createdAt() : Instant.now();

        return jdbcClient.sql(SAVE)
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
        log.debug("Deleting price with id {} in ledger {}", id, ledgerId);
        return jdbcClient.sql(DELETE_BY_ID)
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
