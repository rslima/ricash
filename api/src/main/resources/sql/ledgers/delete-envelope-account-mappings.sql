-- By either side: a mapping whose envelope or account is going away cannot stay.
DELETE FROM envelope_account_mappings
WHERE envelope_id IN (SELECT id FROM envelopes WHERE ledger_id IN (:ledgerIds))
   OR account_id IN (SELECT id FROM accounts WHERE ledger_id IN (:ledgerIds))
