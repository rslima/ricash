-- Every directed pair with at least one stored rate, whatever its source:
-- the choices of the exchange-rate chart.
SELECT DISTINCT from_currency, to_currency
FROM exchange_rates
ORDER BY from_currency, to_currency
