-- Upserts one user's manual rate. A rate the user already entered for the
-- pair and day keeps its id and takes the new value.
INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, created_at, user_id)
VALUES (:id, :fromCurrency, :toCurrency, :rate, :effectiveDate, 'MANUAL', :createdAt, :userId)
ON CONFLICT (user_id, from_currency, to_currency, effective_date) WHERE user_id IS NOT NULL
DO UPDATE SET rate = EXCLUDED.rate
RETURNING id, from_currency, to_currency, rate, effective_date, source, created_at
