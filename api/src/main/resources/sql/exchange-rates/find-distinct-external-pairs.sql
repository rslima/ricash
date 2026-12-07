SELECT DISTINCT from_currency, to_currency
FROM exchange_rates
WHERE source = 'EXTERNAL_API'
ORDER BY from_currency, to_currency
