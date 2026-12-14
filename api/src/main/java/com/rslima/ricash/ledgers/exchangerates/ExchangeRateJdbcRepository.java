package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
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

    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    @Override
    public Optional<ExchangeRate> findRate(String userId, String fromCurrency, String toCurrency, LocalDate date) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/find-rate.sql"))
            .param("userId", userId)
            .param("fromCurrency", fromCurrency)
            .param("toCurrency", toCurrency)
            .param("date", Date.valueOf(date))
            .query(ROW_MAPPER)
            .optional();
    }

    @Override
    public ExchangeRate saveExternal(ExchangeRate exchangeRate) {
        return upsert(sqlFiles.load("exchange-rates/save-external.sql"), null, exchangeRate);
    }

    @Override
    public ExchangeRate saveManual(String userId, ExchangeRate exchangeRate) {
        return upsert(sqlFiles.load("exchange-rates/save-manual.sql"), userId, exchangeRate);
    }

    private ExchangeRate upsert(String sql, String userId, ExchangeRate exchangeRate) {
        final var id = exchangeRate.id() != null ? exchangeRate.id() : UuidCreator.getTimeOrderedEpoch().toString();
        final var createdAt = exchangeRate.createdAt() != null ? exchangeRate.createdAt() : Instant.now();

        var statement = jdbcClient.sql(sql)
            .param("id", id)
            .param("fromCurrency", exchangeRate.fromCurrency())
            .param("toCurrency", exchangeRate.toCurrency())
            .param("rate", exchangeRate.rate())
            .param("effectiveDate", Date.valueOf(exchangeRate.effectiveDate()))
            .param("createdAt", Timestamp.from(createdAt));
        if (userId != null) {
            statement = statement.param("userId", userId);
        }
        // RETURNING gives the stored row: on a conflict, the existing id.
        return statement.query(ROW_MAPPER).single();
    }

    @Override
    public Page<ExchangeRate> findAll(String userId, Pageable pageable) {
        Long total = jdbcClient.sql(sqlFiles.load("exchange-rates/count-all.sql"))
            .param("userId", userId)
            .query(Long.class)
            .single();

        List<ExchangeRate> rates = jdbcClient.sql(sqlFiles.load("exchange-rates/find-all.sql"))
            .param("userId", userId)
            .param("limit", pageable.getPageSize())
            .param("offset", pageable.getOffset())
            .query(ROW_MAPPER)
            .list();

        return new PageImpl<>(rates, pageable, total);
    }

    @Override
    public Optional<ExchangeRate> findVisibleById(String userId, String id) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/find-visible-by-id.sql"))
            .param("userId", userId)
            .param("id", id)
            .query(ROW_MAPPER)
            .optional();
    }

    @Override
    public void deleteById(String userId, String id) {
        jdbcClient.sql(sqlFiles.load("exchange-rates/delete-by-id.sql"))
            .param("userId", userId)
            .param("id", id)
            .update();
    }

    @Override
    public List<CurrencyPair> findPairsToRefresh(LocalDate usedSince) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/find-pairs-to-refresh.sql"))
            .param("usedSince", usedSince)
            .query((rs, rowNum) -> new CurrencyPair(
                rs.getString("from_currency"),
                rs.getString("to_currency")))
            .list();
    }

    @Override
    public List<ExchangeRate> findAllExternal() {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/find-all-external.sql"))
            .query(ROW_MAPPER)
            .list();
    }

    @Override
    public List<CurrencyPair> findDistinctPairs(String userId) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/find-distinct-pairs.sql"))
            .param("userId", userId)
            .query((rs, rowNum) -> new CurrencyPair(
                rs.getString("from_currency"),
                rs.getString("to_currency")))
            .list();
    }

    @Override
    public List<ExchangeRate> findHistory(String userId, String fromCurrency, String toCurrency, LocalDate since) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/find-history.sql"))
            .param("userId", userId)
            .param("fromCurrency", fromCurrency)
            .param("toCurrency", toCurrency)
            .param("since", since == null ? null : Date.valueOf(since), Types.DATE)
            .query(ROW_MAPPER)
            .list();
    }

    @Override
    public int updateExternalRate(String id, BigDecimal rate) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/update-external-rate.sql"))
            .param("id", id)
            .param("rate", rate)
            .update();
    }

    @Override
    public int deleteManualRatesShadowedBy(String fromUserId, String toUserId) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/delete-manual-rates-shadowed-by.sql"))
            .param("fromUserId", fromUserId)
            .param("toUserId", toUserId)
            .update();
    }

    @Override
    public int transferManualRates(String fromUserId, String toUserId) {
        return jdbcClient.sql(sqlFiles.load("exchange-rates/transfer-manual-rates.sql"))
            .param("fromUserId", fromUserId)
            .param("toUserId", toUserId)
            .update();
    }
}
