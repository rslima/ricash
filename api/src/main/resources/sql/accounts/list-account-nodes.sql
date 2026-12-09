-- Every account of the ledger with its own fields and no balance rollup, in
-- creation order: the tree the ledger-to-ledger account copy walks.
SELECT id, parent_account_id, slug, name, description, currency, type, status
FROM accounts
WHERE ledger_id = :ledgerId
ORDER BY created_at, id
