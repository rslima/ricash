SELECT DISTINCT description
FROM transactions
WHERE ledger_id = :ledgerId
ORDER BY description
