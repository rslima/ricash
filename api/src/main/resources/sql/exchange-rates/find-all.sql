SELECT id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
ORDER BY effective_date DESC, from_currency, to_currency
LIMIT :limit OFFSET :offset
