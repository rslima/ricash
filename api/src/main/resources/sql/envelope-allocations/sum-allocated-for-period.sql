SELECT COALESCE(SUM(ea.allocated_amount), 0)
FROM envelope_allocations ea
JOIN envelopes e ON ea.envelope_id = e.id
WHERE e.ledger_id = :ledgerId AND ea.period_year = :year AND ea.period_month = :month
