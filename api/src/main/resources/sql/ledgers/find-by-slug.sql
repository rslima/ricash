SELECT
    id,
    user_id,
    slug,
    name,
    description,
    currency,
    created_at
FROM
    ledgers
WHERE
    user_id = :userId AND
    slug = :slug
