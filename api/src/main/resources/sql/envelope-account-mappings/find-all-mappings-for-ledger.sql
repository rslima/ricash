SELECT m.id, m.envelope_id, m.account_id
FROM envelope_account_mappings m
JOIN envelopes e ON m.envelope_id = e.id
WHERE e.ledger_id = :ledgerId
