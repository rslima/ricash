-- Every rate a provider served (source EXTERNAL_API), grouped by pair for the
-- stored-rate re-fetch. MANUAL rates are never returned.
SELECT id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
WHERE source = 'EXTERNAL_API'
ORDER BY from_currency, to_currency, effective_date
