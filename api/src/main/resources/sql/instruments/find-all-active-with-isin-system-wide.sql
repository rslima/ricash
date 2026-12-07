-- Across all ledgers: feeds the scheduled price refresh.
SELECT id, ledger_id, symbol, name, type, currency, market, isin, status, created_at
FROM instruments
WHERE status = 'ACTIVE' AND isin IS NOT NULL AND isin <> ''
ORDER BY ledger_id, symbol
