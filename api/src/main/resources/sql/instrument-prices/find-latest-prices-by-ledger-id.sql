SELECT DISTINCT ON (p.instrument_id)
    p.id, p.instrument_id, p.price, p.effective_date, p.source, p.created_at
FROM instrument_prices p
JOIN instruments i ON p.instrument_id = i.id
WHERE i.ledger_id = :ledgerId
ORDER BY p.instrument_id, p.effective_date DESC
