SELECT id, currency FROM envelopes
WHERE ledger_id = :ledgerId AND id IN (:envelopeIds)
