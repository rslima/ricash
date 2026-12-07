SELECT id, instrument_id, price, effective_date, source, created_at
FROM instrument_prices
WHERE instrument_id = :instrumentId
ORDER BY effective_date DESC
LIMIT :limit OFFSET :offset
