-- Users are now keyed by the access token's subject (sub), the identity
-- provider's stable identifier, instead of preferred_username (usually the
-- email, which a user can change).
--
-- Existing rows keep their old id until the user's first request after the
-- switch: the API then renames users.id to the subject (users/relink.sql),
-- and ON UPDATE CASCADE moves their ledgers and manual exchange rates along
-- in the same statement.
--
-- Subjects can be longer than the old ids (OIDC allows 255 characters), so
-- every user id column widens; growing a varchar changes only metadata.

ALTER TABLE public.ledgers DROP CONSTRAINT ledgers_user_id_fkey;
ALTER TABLE public.exchange_rates DROP CONSTRAINT exchange_rates_user_id_fkey;

ALTER TABLE public.users ALTER COLUMN id TYPE varchar(255);
ALTER TABLE public.ledgers ALTER COLUMN user_id TYPE varchar(255);
ALTER TABLE public.exchange_rates ALTER COLUMN user_id TYPE varchar(255);

ALTER TABLE public.ledgers
    ADD CONSTRAINT ledgers_user_id_fkey FOREIGN KEY (user_id)
        REFERENCES public.users (id) ON UPDATE CASCADE;

ALTER TABLE public.exchange_rates
    ADD CONSTRAINT exchange_rates_user_id_fkey FOREIGN KEY (user_id)
        REFERENCES public.users (id) ON UPDATE CASCADE ON DELETE CASCADE;
