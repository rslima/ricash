UPDATE instruments
SET symbol = :symbol, name = :name, type = :type, currency = :currency,
    market = :market, isin = :isin, status = :status
WHERE id = :id AND ledger_id = :ledgerId
