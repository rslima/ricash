SELECT COUNT(*)
FROM exchange_rates
WHERE user_id IS NULL OR user_id = :userId
