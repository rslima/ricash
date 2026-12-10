-- Upserts a provider rate, shared by every user. A rate already stored for
-- the pair and day keeps its id and takes the new value; users' manual rates
-- for that day are separate rows and stay as they are.
INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, created_at, user_id)
VALUES (:id, :fromCurrency, :toCurrency, :rate, :effectiveDate, 'EXTERNAL_API', :createdAt, NULL)
ON CONFLICT (from_currency, to_currency, effective_date) WHERE user_id IS NULL
DO UPDATE SET rate = EXCLUDED.rate
RETURNING id, from_currency, to_currency, rate, effective_date, source, created_at
