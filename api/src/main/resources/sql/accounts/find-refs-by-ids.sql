SELECT id, name, currency FROM accounts
WHERE ledger_id = :ledgerId AND id IN (:accountIds)
