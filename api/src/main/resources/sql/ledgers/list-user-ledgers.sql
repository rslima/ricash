SELECT id, user_id, slug, name, description, currency, created_at
FROM ledgers
WHERE user_id = :userId
ORDER BY created_at, id
OFFSET :offset
LIMIT :limit
