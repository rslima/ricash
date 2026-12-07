-- The latest rate effective on or before :date.
SELECT id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
WHERE from_currency = :fromCurrency
  AND to_currency = :toCurrency
  AND effective_date <= :date
ORDER BY effective_date DESC
LIMIT 1
