-- One statement for the whole tree: the parent foreign key is checked when the
-- statement ends. envelope_monthly_summary rows go by cascade.
DELETE FROM envelopes WHERE ledger_id IN (:ledgerIds)
