package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
@Slf4j
public class ExchangeRateJdbcRepository implements ExchangeRateRepository {

    private static final RowMapper<ExchangeRate> ROW_MAPPER = (rs, rowNum) -> new ExchangeRate(
        rs.getString("id"),
        rs.getString("from_currency"),
        rs.getString("to_currency"),
        rs.getBigDecimal("rate"),
        rs.getDate("effective_date").toLocalDate(),
        rs.getString("source"),
        rs.getTimestamp("created_at").toInstant()
    );

    private static final String FIND_RATE = SqlFiles.load("exchange-rates/find-rate.sql");
    private static final String SAVE = SqlFiles.load("exchange-rates/save.sql");
    private static final String COUNT_ALL = SqlFiles.load("exchange-rates/count-all.sql");
    private static final String FIND_ALL = SqlFiles.load("exchange-rates/find-all.sql");
    private static final String DELETE_BY_ID = SqlFiles.load("exchange-rates/delete-by-id.sql");
    private static final String FIND_DISTINCT_EXTERNAL_PAIRS = SqlFiles.load("exchange-rates/find-distinct-external-pairs.sql");

    private final JdbcClient jdbcClient;

    @Override
    public Optional<ExchangeRate> findRate(String fromCurrency, String toCurrency, LocalDate date) {
        log.debug("Finding exchange rate from {} to {} for date {}", fromCurrency, toCurrency, date);

        return jdbcClient.sql(FIND_RATE)
            .param("fromCurrency", fromCurrency)
            .param("toCurrency", toCurrency)
            .param("date", Date.valueOf(date))
            .query(ROW_MAPPER)
            .optional();
    }

    @Override
    public ExchangeRate save(ExchangeRate exchangeRate) {
        log.debug("Saving exchange rate: {} {} -> {} on {}",
            exchangeRate.rate(), exchangeRate.fromCurrency(), exchangeRate.toCurrency(), exchangeRate.effectiveDate());

        final var id = exchangeRate.id() != null ? exchangeRate.id() : UuidCreator.getTimeOrderedEpoch().toString();
        final var createdAt = exchangeRate.createdAt() != null ? exchangeRate.createdAt() : Instant.now();

        jdbcClient.sql(SAVE)
            .param("id", id)
            .param("fromCurrency", exchangeRate.fromCurrency())
            .param("toCurrency", exchangeRate.toCurrency())
            .param("rate", exchangeRate.rate())
            .param("effectiveDate", Date.valueOf(exchangeRate.effectiveDate()))
            .param("source", exchangeRate.source())
            .param("createdAt", Timestamp.from(createdAt))
            .update();

        return new ExchangeRate(
            id,
            exchangeRate.fromCurrency(),
            exchangeRate.toCurrency(),
            exchangeRate.rate(),
            exchangeRate.effectiveDate(),
            exchangeRate.source(),
            createdAt
        );
    }

    @Override
    public Page<ExchangeRate> findAll(Pageable pageable) {
        log.debug("Finding all exchange rates with pagination: page={}, size={}", pageable.getPageNumber(), pageable.getPageSize());

        // Count total
        Long total = jdbcClient.sql(COUNT_ALL)
            .query(Long.class)
            .single();

        // Query with pagination
        List<ExchangeRate> rates = jdbcClient.sql(FIND_ALL)
            .param("limit", pageable.getPageSize())
            .param("offset", pageable.getOffset())
            .query(ROW_MAPPER)
            .list();

        return new PageImpl<>(rates, pageable, total);
    }

    @Override
    public void deleteById(String id) {
        log.debug("Deleting exchange rate with id {}", id);
        jdbcClient.sql(DELETE_BY_ID)
            .param("id", id)
            .update();
    }

    @Override
    public List<CurrencyPair> findDistinctExternalPairs() {
        return jdbcClient.sql(FIND_DISTINCT_EXTERNAL_PAIRS)
            .query((rs, rowNum) -> new CurrencyPair(
                rs.getString("from_currency"),
                rs.getString("to_currency")))
            .list();
    }
}
