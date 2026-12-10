-- Manual exchange rates become per user. Until now every rate was a global
-- row: a manual rate one user entered replaced the provider rate for that
-- pair and day in everyone's conversions.
--
-- From now on:
--  * Provider rates (EXTERNAL_API) are shared market data: user_id is NULL.
--  * Manual rates belong to the user who entered them: user_id is set, and
--    only that user's lookups, lists and charts see them.
--
-- A user and the provider may both hold a rate for the same pair and day,
-- so the single unique key becomes two partial unique indexes.

ALTER TABLE public.exchange_rates
    ADD COLUMN user_id varchar(50) REFERENCES public.users (id) ON DELETE CASCADE;

ALTER TABLE public.exchange_rates
    DROP CONSTRAINT uk_exchange_rates_currency_date;

-- Existing manual rates recorded no author. Each one becomes a copy owned by
-- every existing user, so nobody's conversions change. Users who sign up
-- later start with provider rates only. Copies get random UUIDs: production
-- runs PostgreSQL 17, which has no uuidv7().
INSERT INTO public.exchange_rates
    (id, from_currency, to_currency, rate, effective_date, source, created_at, user_id)
SELECT gen_random_uuid()::text, r.from_currency, r.to_currency, r.rate, r.effective_date,
       r.source, r.created_at, u.id
FROM public.exchange_rates r
CROSS JOIN public.users u
WHERE r.source = 'MANUAL'
  AND r.user_id IS NULL;

DELETE FROM public.exchange_rates
WHERE source = 'MANUAL'
  AND user_id IS NULL;

ALTER TABLE public.exchange_rates
    ADD CONSTRAINT chk_exchange_rates_manual_owner CHECK ((source = 'MANUAL') = (user_id IS NOT NULL));

-- One provider rate per pair and day.
CREATE UNIQUE INDEX uk_exchange_rates_provider
    ON public.exchange_rates (from_currency, to_currency, effective_date)
    WHERE user_id IS NULL;

-- One manual rate per user, pair and day. Leading with user_id, it also
-- serves the foreign key's cascade.
CREATE UNIQUE INDEX uk_exchange_rates_user
    ON public.exchange_rates (user_id, from_currency, to_currency, effective_date)
    WHERE user_id IS NOT NULL;
