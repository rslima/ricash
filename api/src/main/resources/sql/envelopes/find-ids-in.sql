SELECT id FROM envelopes
WHERE ledger_id = :ledgerId AND id IN (:envelopeIds)
