-- Deletes a rate :userId sees. Whether they may delete a provider rate is
-- decided before this runs.
DELETE FROM exchange_rates
WHERE id = :id
  AND (user_id IS NULL OR user_id = :userId)
