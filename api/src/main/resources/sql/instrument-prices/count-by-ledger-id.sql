SELECT COUNT(*) FROM instrument_prices p
JOIN instruments i ON p.instrument_id = i.id
WHERE i.ledger_id = :ledgerId
