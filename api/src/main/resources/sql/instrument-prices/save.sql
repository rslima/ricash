-- RETURNING reflects the conflict path: the existing row keeps its original id
-- and created_at, and callers must see those, not the tentative ones generated
-- for the insert attempt.
INSERT INTO instrument_prices (id, instrument_id, price, effective_date, source, created_at)
VALUES (:id, :instrumentId, :price, :effectiveDate, :source, :createdAt)
ON CONFLICT (instrument_id, effective_date)
DO UPDATE SET price = EXCLUDED.price, source = EXCLUDED.source
RETURNING id, instrument_id, price, effective_date, source, created_at
