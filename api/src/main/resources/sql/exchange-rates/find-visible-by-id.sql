-- A rate :userId sees: a provider rate or one of their own manual rates.
SELECT id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
WHERE id = :id
  AND (user_id IS NULL OR user_id = :userId)
