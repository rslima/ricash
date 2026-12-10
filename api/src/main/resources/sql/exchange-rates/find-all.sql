-- The rates :userId sees: every provider rate and the user's own manual rates.
SELECT id, from_currency, to_currency, rate, effective_date, source, created_at
FROM exchange_rates
WHERE user_id IS NULL OR user_id = :userId
ORDER BY effective_date DESC, from_currency, to_currency, source
LIMIT :limit OFFSET :offset
