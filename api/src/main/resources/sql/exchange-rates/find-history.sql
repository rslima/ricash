-- One pair's rates in date order from :since on (all of them when :since is
-- null), for the exchange-rate chart.
SELECT id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
WHERE from_currency = :fromCurrency
  AND to_currency = :toCurrency
  AND effective_date >= COALESCE(CAST(:since AS date), '-infinity'::date)
ORDER BY effective_date
