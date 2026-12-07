-- Scoped through the parent transaction's ledger, so an id from another
-- ledger never touches its entries.
DELETE FROM transaction_entries te
USING transactions t
WHERE te.transaction_id = t.id
  AND t.id = :transactionId
  AND t.ledger_id = :ledgerId
