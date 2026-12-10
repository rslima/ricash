-- The user's manual exchange rates go by cascade (V16). Their ledgers must be
-- gone already: ledgers.user_id has no ON DELETE action.
DELETE FROM users WHERE id = :id
