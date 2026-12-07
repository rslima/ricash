SELECT type, currency FROM accounts
WHERE id = :accountId AND ledger_id = :ledgerId
