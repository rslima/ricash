-- The latest rate effective on or before :date that :userId may use: a
-- provider rate or one of the user's own manual rates. On a day with both,
-- the user's own rate wins.
SELECT id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
WHERE from_currency = :fromCurrency
  AND to_currency = :toCurrency
  AND effective_date <= :date
  AND (user_id IS NULL OR user_id = :userId)
ORDER BY effective_date DESC, (user_id IS NOT NULL) DESC
LIMIT 1
