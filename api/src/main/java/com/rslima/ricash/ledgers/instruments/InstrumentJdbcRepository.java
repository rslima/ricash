package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@RequiredArgsConstructor
@Slf4j
public class InstrumentJdbcRepository implements InstrumentRepository {

    private static final String FIND_BY_ID = SqlFiles.load("instruments/find-by-id.sql");
    private static final String FIND_IDS_IN = SqlFiles.load("instruments/find-ids-in.sql");
    private static final String FIND_BY_LEDGER_ID_AND_SYMBOL = SqlFiles.load("instruments/find-by-ledger-id-and-symbol.sql");
    private static final String COUNT_BY_LEDGER_ID = SqlFiles.load("instruments/count-by-ledger-id.sql");
    private static final String FIND_BY_LEDGER_ID = SqlFiles.load("instruments/find-by-ledger-id.sql");
    private static final String FIND_ALL_BY_LEDGER_ID = SqlFiles.load("instruments/find-all-by-ledger-id.sql");
    private static final String FIND_ALL_ACTIVE_WITH_ISIN_SYSTEM_WIDE = SqlFiles.load("instruments/find-all-active-with-isin-system-wide.sql");
    private static final String SAVE = SqlFiles.load("instruments/save.sql");
    private static final String UPDATE = SqlFiles.load("instruments/update.sql");
    private static final String DELETE_BY_ID = SqlFiles.load("instruments/delete-by-id.sql");

    private final JdbcClient jdbcClient;

    @Override
    public Optional<Instrument> findById(String ledgerId, String id) {
        log.debug("Finding instrument by id {} in ledger {}", id, ledgerId);

        return jdbcClient.sql(FIND_BY_ID)
            .param("id", id)
            .param("ledgerId", ledgerId)
            .query(this::mapRow)
            .optional();
    }

    @Override
    public Set<String> findIdsIn(String ledgerId, Collection<String> ids) {
        if (ids.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbcClient.sql(FIND_IDS_IN)
            .param("ledgerId", ledgerId)
            .param("ids", List.copyOf(ids))
            .query(String.class)
            .list());
    }

    @Override
    public Optional<Instrument> findByLedgerIdAndSymbol(String ledgerId, String symbol) {
        log.debug("Finding instrument by ledger {} and symbol {}", ledgerId, symbol);

        return jdbcClient.sql(FIND_BY_LEDGER_ID_AND_SYMBOL)
            .param("ledgerId", ledgerId)
            .param("symbol", symbol)
            .query(this::mapRow)
            .optional();
    }

    @Override
    public Page<Instrument> findByLedgerId(String ledgerId, Pageable pageable) {
        log.debug("Finding instruments for ledger {} with pagination", ledgerId);

        Long total = jdbcClient.sql(COUNT_BY_LEDGER_ID)
            .param("ledgerId", ledgerId)
            .query(Long.class)
            .single();

        List<Instrument> instruments = jdbcClient.sql(FIND_BY_LEDGER_ID)
            .param("ledgerId", ledgerId)
            .param("limit", pageable.getPageSize())
            .param("offset", pageable.getOffset())
            .query(this::mapRow)
            .list();

        return new PageImpl<>(instruments, pageable, total);
    }

    @Override
    public List<Instrument> findAllByLedgerId(String ledgerId) {
        log.debug("Finding all instruments for ledger {}", ledgerId);

        return jdbcClient.sql(FIND_ALL_BY_LEDGER_ID)
            .param("ledgerId", ledgerId)
            .query(this::mapRow)
            .list();
    }

    @Override
    public List<Instrument> findAllActiveWithIsinSystemWide() {
        log.debug("Finding all active instruments with an ISIN across all ledgers");

        return jdbcClient.sql(FIND_ALL_ACTIVE_WITH_ISIN_SYSTEM_WIDE)
            .query(this::mapRow)
            .list();
    }

    @Override
    public Instrument save(Instrument instrument) {
        log.debug("Saving instrument: {}", instrument.symbol());

        final var id = instrument.id() != null ? instrument.id() : UuidCreator.getTimeOrderedEpoch().toString();
        final var createdAt = instrument.createdAt() != null ? instrument.createdAt() : Instant.now();

        jdbcClient.sql(SAVE)
            .param("id", id)
            .param("ledgerId", instrument.ledgerId())
            .param("symbol", instrument.symbol())
            .param("name", instrument.name())
            .param("type", instrument.type().name())
            .param("currency", instrument.currency())
            .param("market", instrument.market())
            .param("isin", instrument.isin())
            .param("status", instrument.status().name())
            .param("createdAt", Timestamp.from(createdAt))
            .update();

        return new Instrument(
            id,
            instrument.ledgerId(),
            instrument.symbol(),
            instrument.name(),
            instrument.type(),
            instrument.currency(),
            instrument.market(),
            instrument.isin(),
            instrument.status(),
            createdAt
        );
    }

    @Override
    public Instrument update(Instrument instrument) {
        log.debug("Updating instrument: {}", instrument.id());

        jdbcClient.sql(UPDATE)
            .param("id", instrument.id())
            .param("ledgerId", instrument.ledgerId())
            .param("symbol", instrument.symbol())
            .param("name", instrument.name())
            .param("type", instrument.type().name())
            .param("currency", instrument.currency())
            .param("market", instrument.market())
            .param("isin", instrument.isin())
            .param("status", instrument.status().name())
            .update();

        return instrument;
    }

    @Override
    public void deleteById(String ledgerId, String id) {
        log.debug("Deleting instrument with id {} in ledger {}", id, ledgerId);
        jdbcClient.sql(DELETE_BY_ID)
            .param("id", id)
            .param("ledgerId", ledgerId)
            .update();
    }

    private Instrument mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Instrument(
            rs.getString("id"),
            rs.getString("ledger_id"),
            rs.getString("symbol"),
            rs.getString("name"),
            InstrumentType.valueOf(rs.getString("type")),
            rs.getString("currency"),
            rs.getString("market"),
            rs.getString("isin"),
            InstrumentStatus.valueOf(rs.getString("status")),
            rs.getTimestamp("created_at").toInstant()
        );
    }
}
