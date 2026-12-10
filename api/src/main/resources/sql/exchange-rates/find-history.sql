-- One pair's rates in date order from :since on (all of them when :since is
-- null), for the exchange-rate chart: one point per day, the user's own
-- manual rate where they entered one, else the provider rate.
SELECT DISTINCT ON (effective_date) id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
WHERE from_currency = :fromCurrency
  AND to_currency = :toCurrency
  AND effective_date >= COALESCE(CAST(:since AS date), '-infinity'::date)
  AND (user_id IS NULL OR user_id = :userId)
ORDER BY effective_date, (user_id IS NOT NULL) DESC
