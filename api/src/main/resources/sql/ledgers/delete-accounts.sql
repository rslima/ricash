-- One statement for the whole tree: the parent foreign key is checked when the
-- statement ends. account_balance_summary and monthly_account_summary rows go
-- by cascade.
DELETE FROM accounts WHERE ledger_id IN (:ledgerIds)
