-- Gives one user's manual rates to another.
UPDATE exchange_rates
SET user_id = :toUserId
WHERE user_id = :fromUserId
