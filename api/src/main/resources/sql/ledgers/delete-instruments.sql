-- instrument_prices rows go by cascade.
DELETE FROM instruments WHERE ledger_id IN (:ledgerIds)
