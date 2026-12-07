UPDATE ledgers SET name = :name, description = :description
WHERE user_id = :userId AND slug = :slug
