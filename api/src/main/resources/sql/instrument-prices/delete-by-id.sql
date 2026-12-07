DELETE FROM instrument_prices p
USING instruments i
WHERE p.id = :id AND i.id = p.instrument_id AND i.ledger_id = :ledgerId
