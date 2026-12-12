-- The ISIN/currency listings whose prices the daily refresh fetches for the
-- user's active instruments, across all their ledgers, leaving out the
-- instrument being written.
SELECT DISTINCT UPPER(TRIM(i.isin)) AS isin, UPPER(i.currency) AS currency
FROM instruments i
JOIN ledgers l ON l.id = i.ledger_id
WHERE l.user_id = :userId
  AND i.status = 'ACTIVE'
  AND i.isin IS NOT NULL AND TRIM(i.isin) <> ''
  AND i.id <> :excludedInstrumentId
