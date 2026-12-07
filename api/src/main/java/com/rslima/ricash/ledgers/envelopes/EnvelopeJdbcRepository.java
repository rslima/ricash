package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@RequiredArgsConstructor
@Slf4j
public class EnvelopeJdbcRepository implements EnvelopeRepository {
    private static final String LIST_LEDGER_ENVELOPES = SqlFiles.load("envelopes/list-ledger-envelopes.sql");
    private static final String COUNT_LEDGER_ENVELOPES = SqlFiles.load("envelopes/count-ledger-envelopes.sql");
    private static final String FIND_ALL_BY_LEDGER = SqlFiles.load("envelopes/find-all-by-ledger.sql");
    private static final String FIND_BY_ID = SqlFiles.load("envelopes/find-by-id.sql");
    private static final String FIND_IDS_IN = SqlFiles.load("envelopes/find-ids-in.sql");
    private static final String CREATE = SqlFiles.load("envelopes/create.sql");
    private static final String UPDATE = SqlFiles.load("envelopes/update.sql");
    private static final String FIND_CHILD_ENVELOPE_IDS = SqlFiles.load("envelopes/find-child-envelope-ids.sql");
    private static final String HAS_TRANSACTION_ENTRIES = SqlFiles.load("envelopes/has-transaction-entries.sql");
    private static final String DELETE = SqlFiles.load("envelopes/delete.sql");

    private final JdbcClient jdbcClient;

    record DBEnvelope(String id, String ledgerId, String parentEnvelopeId, String name, String description,
                      String currency, String type, String status, Instant createdAt) {
    }

    @Override
    public Page<Envelope> listLedgerEnvelopes(String ledgerId, Pageable pageRequest) {
        final var dbEnvelopes = jdbcClient.sql(LIST_LEDGER_ENVELOPES)
                .param("ledgerId", ledgerId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBEnvelope.class)
                .list();

        final var total = jdbcClient.sql(COUNT_LEDGER_ENVELOPES)
                .param("ledgerId", ledgerId)
                .query(Long.class)
                .single();

        List<Envelope> envelopes = dbEnvelopes.stream()
                .map(this::toEnvelope)
                .toList();

        return new PageImpl<>(envelopes, pageRequest, total);
    }

    @Override
    public List<Envelope> findAllByLedger(String ledgerId) {
        return jdbcClient.sql(FIND_ALL_BY_LEDGER)
                .param("ledgerId", ledgerId)
                .query(DBEnvelope.class)
                .list()
                .stream()
                .map(this::toEnvelope)
                .toList();
    }

    @Override
    public Optional<Envelope> findById(String ledgerId, String envelopeId) {
        return jdbcClient.sql(FIND_BY_ID)
                .param("ledgerId", ledgerId)
                .param("envelopeId", envelopeId)
                .query(DBEnvelope.class)
                .optional()
                .map(this::toEnvelope);
    }

    @Override
    public Set<String> findIdsIn(String ledgerId, Collection<String> envelopeIds) {
        if (envelopeIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbcClient.sql(FIND_IDS_IN)
                .param("ledgerId", ledgerId)
                .param("envelopeIds", List.copyOf(envelopeIds))
                .query(String.class)
                .list());
    }

    @Override
    public Envelope create(String ledgerId, Envelope envelope) {
        jdbcClient.sql(CREATE)
                .param("id", envelope.id())
                .param("ledgerId", ledgerId)
                .param("parentEnvelopeId", envelope.parentEnvelopeId())
                .param("name", envelope.name())
                .param("description", envelope.description())
                .param("currency", envelope.currency())
                .param("type", envelope.type().name())
                .param("status", envelope.status().name())
                .param("createdAt", Timestamp.from(envelope.createdAt()))
                .update();

        return envelope;
    }

    @Override
    public Envelope update(String ledgerId, String envelopeId, String name, String description, EnvelopeType type, String currency, EnvelopeStatus status, String parentEnvelopeId) {
        jdbcClient.sql(UPDATE)
                .param("ledgerId", ledgerId)
                .param("envelopeId", envelopeId)
                .param("name", name)
                .param("description", description)
                .param("type", type.name())
                .param("currency", currency)
                .param("status", status.name())
                .param("parentEnvelopeId", parentEnvelopeId)
                .update();

        return findById(ledgerId, envelopeId).orElseThrow();
    }

    @Override
    public List<String> findChildEnvelopeIds(String ledgerId, String envelopeId) {
        return jdbcClient.sql(FIND_CHILD_ENVELOPE_IDS)
                .param("ledgerId", ledgerId)
                .param("envelopeId", envelopeId)
                .query(String.class)
                .list();
    }

    @Override
    public boolean hasTransactionEntries(String envelopeId) {
        return jdbcClient.sql(HAS_TRANSACTION_ENTRIES)
                .param("envelopeId", envelopeId)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public void delete(String ledgerId, String envelopeId) {
        jdbcClient.sql(DELETE)
                .param("ledgerId", ledgerId)
                .param("envelopeId", envelopeId)
                .update();
    }

    private Envelope toEnvelope(DBEnvelope dbEnvelope) {
        return new Envelope(
                dbEnvelope.id(),
                dbEnvelope.name(),
                dbEnvelope.description(),
                dbEnvelope.currency(),
                EnvelopeType.valueOf(dbEnvelope.type()),
                EnvelopeStatus.valueOf(dbEnvelope.status()),
                dbEnvelope.createdAt(),
                dbEnvelope.parentEnvelopeId(),
                new ArrayList<>()
        );
    }
}
