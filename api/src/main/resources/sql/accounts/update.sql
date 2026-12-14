UPDATE accounts SET name = :name, description = :description, type = :type, currency = :currency,
    parent_account_id = :parentAccountId, status = :status
WHERE ledger_id = :ledgerId AND id = :accountId
