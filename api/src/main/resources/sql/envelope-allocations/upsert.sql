-- Atomic create-or-replace of an envelope-month allocation: a concurrent
-- writer of the same period makes this wait and then update its row instead
-- of failing the unique key. On the update path the existing row keeps its id
-- and created_at; RETURNING reflects that.
INSERT INTO envelope_allocations (id, envelope_id, period_year, period_month, allocated_amount, notes, created_at, updated_at)
VALUES (:id, :envelopeId, :year, :month, :allocatedAmount, :notes, :now, :now)
ON CONFLICT (envelope_id, period_year, period_month)
DO UPDATE SET allocated_amount = EXCLUDED.allocated_amount,
              notes = EXCLUDED.notes,
              updated_at = EXCLUDED.updated_at
RETURNING id, envelope_id, period_year, period_month, allocated_amount, notes, created_at, updated_at
