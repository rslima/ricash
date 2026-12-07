SELECT id, envelope_id, period_year, period_month, allocated_amount, notes, created_at, updated_at
FROM envelope_allocations
WHERE envelope_id = :envelopeId
ORDER BY period_year DESC, period_month DESC
