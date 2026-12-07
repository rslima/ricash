SELECT COUNT(DISTINCT t.id) FROM transactions t
INNER JOIN transaction_entries te ON t.id = te.transaction_id
WHERE t.ledger_id = :ledgerId AND te.account_id = :accountId
