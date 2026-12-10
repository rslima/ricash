-- First of the statements that empty ledgers (LedgerJdbcRepository.deleteAll),
-- run in foreign-key order. Only the given ledgers' own entries: an entry of
-- another ledger that points at one of their accounts, envelopes or instruments
-- makes a later statement fail, and the transaction rolls everything back.
-- The V12/V13 summary triggers fire per row here, while every account and
-- envelope still exists; the summary rows go with them by cascade.
DELETE FROM transaction_entries te
USING transactions t
WHERE te.transaction_id = t.id
  AND t.ledger_id IN (:ledgerIds)
