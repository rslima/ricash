-- Every directed pair with at least one rate :userId sees (a provider rate or
-- one of their own manual rates): the choices of the exchange-rate chart.
SELECT DISTINCT from_currency, to_currency
FROM exchange_rates
WHERE user_id IS NULL OR user_id = :userId
ORDER BY from_currency, to_currency
