SELECT COUNT(*) FROM transactions
WHERE ledger_id = :ledgerId AND description ILIKE :description
