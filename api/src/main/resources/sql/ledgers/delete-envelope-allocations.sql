DELETE FROM envelope_allocations ea
USING envelopes e
WHERE ea.envelope_id = e.id
  AND e.ledger_id IN (:ledgerIds)
