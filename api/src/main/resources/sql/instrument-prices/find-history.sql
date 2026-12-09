-- One instrument's prices in date order from :since on (all of them when
-- :since is null), scoped to the ledger, for the price chart.
SELECT p.id, p.instrument_id, p.price, p.effective_date, p.source, p.created_at
FROM instrument_prices p
JOIN instruments i ON p.instrument_id = i.id
WHERE i.ledger_id = :ledgerId
  AND p.instrument_id = :instrumentId
  AND p.effective_date >= COALESCE(CAST(:since AS date), '-infinity'::date)
ORDER BY p.effective_date
