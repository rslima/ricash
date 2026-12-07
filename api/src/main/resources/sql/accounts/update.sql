UPDATE accounts SET name = :name, description = :description, type = :type, currency = :currency, parent_account_id = :parentAccountId
WHERE ledger_id = :ledgerId AND id = :accountId
