SELECT id, envelope_id, account_id
FROM envelope_account_mappings
WHERE envelope_id = :envelopeId
