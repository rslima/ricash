UPDATE transactions SET date = :date, description = :description
WHERE id = :id AND ledger_id = :ledgerId
