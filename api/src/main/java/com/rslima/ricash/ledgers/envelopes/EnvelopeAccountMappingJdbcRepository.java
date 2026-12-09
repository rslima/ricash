package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.sql.SqlFiles;
import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RequiredArgsConstructor
public class EnvelopeAccountMappingJdbcRepository implements EnvelopeAccountMappingRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    record DBMapping(String id, String envelopeId, String accountId) {
    }

    @Override
    public List<EnvelopeAccountMapping> findByEnvelopeId(String envelopeId) {
        return jdbcClient.sql(sqlFiles.load("envelope-account-mappings/find-by-envelope-id.sql"))
                .param("envelopeId", envelopeId)
                .query(DBMapping.class)
                .list()
                .stream()
                .map(db -> new EnvelopeAccountMapping(db.id(), db.envelopeId(), db.accountId()))
                .toList();
    }

    @Override
    public void setMappingsForEnvelope(String envelopeId, List<String> accountIds) {
        // First, remove existing mappings for this envelope
        jdbcClient.sql(sqlFiles.load("envelope-account-mappings/delete-by-envelope-id.sql"))
                .param("envelopeId", envelopeId)
                .update();

        // Also remove any mappings for these accounts (since each account can only map to one envelope)
        if (!accountIds.isEmpty()) {
            for (String accountId : accountIds) {
                jdbcClient.sql(sqlFiles.load("envelope-account-mappings/delete-by-account-id.sql"))
                        .param("accountId", accountId)
                        .update();
            }
        }

        // Insert new mappings
        for (String accountId : accountIds) {
            var id = UuidCreator.getTimeOrderedEpoch().toString();
            jdbcClient.sql(sqlFiles.load("envelope-account-mappings/insert.sql"))
                    .param("id", id)
                    .param("envelopeId", envelopeId)
                    .param("accountId", accountId)
                    .update();
        }
    }

    @Override
    public void addMapping(String envelopeId, String accountId) {
        jdbcClient.sql(sqlFiles.load("envelope-account-mappings/insert.sql"))
                .param("id", UuidCreator.getTimeOrderedEpoch().toString())
                .param("envelopeId", envelopeId)
                .param("accountId", accountId)
                .update();
    }

    @Override
    public void deleteByEnvelopeId(String envelopeId) {
        jdbcClient.sql(sqlFiles.load("envelope-account-mappings/delete-by-envelope-id.sql"))
                .param("envelopeId", envelopeId)
                .update();
    }

    @Override
    public Map<String, String> findAllMappingsForLedger(String ledgerId) {
        var mappings = jdbcClient.sql(sqlFiles.load("envelope-account-mappings/find-all-mappings-for-ledger.sql"))
                .param("ledgerId", ledgerId)
                .query(DBMapping.class)
                .list();

        Map<String, String> result = new HashMap<>();
        for (var mapping : mappings) {
            result.put(mapping.accountId(), mapping.envelopeId());
        }
        return result;
    }
}
