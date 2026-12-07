SELECT id, ledger_id, symbol, name, type, currency, market, isin, status, created_at
FROM instruments
WHERE ledger_id = :ledgerId
ORDER BY symbol
LIMIT :limit OFFSET :offset
