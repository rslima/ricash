SELECT id, ledger_id, symbol, name, type, currency, market, isin, status, created_at
FROM instruments
WHERE id = :id AND ledger_id = :ledgerId
