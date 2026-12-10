package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RequiredArgsConstructor
public class EnvelopeJdbcRepository implements EnvelopeRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    record DBEnvelope(String id, String ledgerId, String parentEnvelopeId, String name, String description,
                      String currency, String type, String status, Instant createdAt) {
    }

    @Override
    public Page<Envelope> listLedgerEnvelopes(String ledgerId, Pageable pageRequest) {
        final var dbEnvelopes = jdbcClient.sql(sqlFiles.load("envelopes/list-ledger-envelopes.sql"))
                .param("ledgerId", ledgerId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBEnvelope.class)
                .list();

        final var total = jdbcClient.sql(sqlFiles.load("envelopes/count-ledger-envelopes.sql"))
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
        return jdbcClient.sql(sqlFiles.load("envelopes/find-all-by-ledger.sql"))
                .param("ledgerId", ledgerId)
                .query(DBEnvelope.class)
                .list()
                .stream()
                .map(this::toEnvelope)
                .toList();
    }

    @Override
    public Optional<Envelope> findById(String ledgerId, String envelopeId) {
        return jdbcClient.sql(sqlFiles.load("envelopes/find-by-id.sql"))
                .param("ledgerId", ledgerId)
                .param("envelopeId", envelopeId)
                .query(DBEnvelope.class)
                .optional()
                .map(this::toEnvelope);
    }

    @Override
    public Map<String, String> findCurrenciesByIds(String ledgerId, Collection<String> envelopeIds) {
        if (envelopeIds.isEmpty()) {
            return Map.of();
        }
        return jdbcClient.sql(sqlFiles.load("envelopes/find-currencies-by-ids.sql"))
                .param("ledgerId", ledgerId)
                .param("envelopeIds", List.copyOf(envelopeIds))
                .query((rs, n) -> Map.entry(rs.getString("id"), rs.getString("currency")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    public Set<String> findIdsIn(String ledgerId, Collection<String> envelopeIds) {
        if (envelopeIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbcClient.sql(sqlFiles.load("envelopes/find-ids-in.sql"))
                .param("ledgerId", ledgerId)
                .param("envelopeIds", List.copyOf(envelopeIds))
                .query(String.class)
                .list());
    }

    @Override
    public Envelope create(String ledgerId, Envelope envelope) {
        jdbcClient.sql(sqlFiles.load("envelopes/create.sql"))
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
        jdbcClient.sql(sqlFiles.load("envelopes/update.sql"))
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
        return jdbcClient.sql(sqlFiles.load("envelopes/find-child-envelope-ids.sql"))
                .param("ledgerId", ledgerId)
                .param("envelopeId", envelopeId)
                .query(String.class)
                .list();
    }

    @Override
    public boolean hasTransactionEntries(String envelopeId) {
        return jdbcClient.sql(sqlFiles.load("envelopes/has-transaction-entries.sql"))
                .param("envelopeId", envelopeId)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public void delete(String ledgerId, String envelopeId) {
        jdbcClient.sql(sqlFiles.load("envelopes/delete.sql"))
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
