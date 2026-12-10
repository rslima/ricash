-- The month's allocations per currency: an allocation is in its envelope's currency.
SELECT e.currency, SUM(ea.allocated_amount) AS total
FROM envelope_allocations ea
JOIN envelopes e ON ea.envelope_id = e.id
WHERE e.ledger_id = :ledgerId AND ea.period_year = :year AND ea.period_month = :month
GROUP BY e.currency
