-- Deletes one user's manual rates for a pair and day another user has a
-- manual rate for too, before the first user's rates move to the second (one
-- manual rate per user, pair and day).
DELETE FROM exchange_rates moving
WHERE moving.user_id = :fromUserId
  AND EXISTS (
    SELECT 1 FROM exchange_rates kept
    WHERE kept.user_id = :toUserId
      AND kept.from_currency = moving.from_currency
      AND kept.to_currency = moving.to_currency
      AND kept.effective_date = moving.effective_date
  )
