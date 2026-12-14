-- Gives a ledger to another user, under a slug free for them. Everything in
-- the ledger hangs off its id, so it all follows.
UPDATE ledgers
SET user_id = :toUserId, slug = :slug
WHERE id = :id AND user_id = :fromUserId
