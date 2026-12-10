-- Moves a user keyed by their pre-V17 id (the token's preferred_username) to
-- their token subject. Their ledgers and manual exchange rates follow through
-- ON UPDATE CASCADE. Matches nothing when there is no such user, or when a
-- user with that subject already exists.
UPDATE public.users
SET id = :subject
WHERE id = :legacyId
  AND NOT EXISTS (SELECT 1 FROM public.users WHERE id = :subject)
