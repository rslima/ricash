-- Every price of one instrument, oldest first, scoped through the
-- instrument's ledger: the price history an instrument copy carries over.
SELECT p.id, p.instrument_id, p.price, p.effective_date, p.source, p.created_at
FROM instrument_prices p
JOIN instruments i ON i.id = p.instrument_id
WHERE i.ledger_id = :ledgerId
  AND p.instrument_id = :instrumentId
ORDER BY p.effective_date
