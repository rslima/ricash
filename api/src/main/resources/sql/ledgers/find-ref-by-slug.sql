SELECT id, slug, currency FROM ledgers
WHERE user_id = :userId AND slug = :slug
