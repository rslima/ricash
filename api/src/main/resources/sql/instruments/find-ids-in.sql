SELECT id FROM instruments
WHERE ledger_id = :ledgerId AND id IN (:ids)
