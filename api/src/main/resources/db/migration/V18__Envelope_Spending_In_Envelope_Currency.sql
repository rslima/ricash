-- Envelope spending counts in the envelope's own currency.
--
-- Until now the V13 trigger stored an envelope's spending in the paying
-- account's currency (the entry's effective amount), one summary row per
-- currency, and the budget added those rows up whatever their currency: a BRL
-- envelope paid from a USD card had dollars subtracted from reais.
--
-- From here on an entry counts toward its envelope in the envelope's currency:
--   1. its original amount, when that is in the envelope's currency (R$100
--      charged to a USD card counts R$100);
--   2. else its converted amount (to_amount), when that is;
--   3. else envelope_amount, which the API now converts at the transaction
--      date (same rates and rules as the account conversion) and stores.
--
-- Existing entries of the third kind get envelope_amount from the stored
-- rates, by ExchangeRateServiceBean.getRate's rules: the latest rate on or
-- before the transaction date, provider rates plus the ledger owner's manual
-- rates (the owner's winning a same-day tie), the direct pair first, else the
-- inverse pair inverted (6 decimals), the amount rounded to cents. An entry
-- with no stored rate keeps a NULL envelope_amount, counts toward no envelope
-- until it is edited, and is counted in a NOTICE (Flyway logs it as "DB:").
--
-- envelope_monthly_summary is then rebuilt; its currency column stays (it is
-- part of the key) and always holds the envelope's currency.
--
-- During a deploy the old container writes through this trigger too: a
-- third-kind entry it writes has no envelope_amount until edited.

ALTER TABLE public.transaction_entries ADD COLUMN envelope_amount numeric(20, 2);

-- Backfill, under the V13 trigger function, which ignores the new column: the
-- update's summary deltas (remove the old row, add the new) cancel out.
WITH needs AS (
    SELECT te.id, te.amount, te.currency AS from_currency, e.currency AS to_currency,
           t.date, l.user_id
    FROM public.transaction_entries te
    JOIN public.envelopes e ON e.id = te.envelope_id
    JOIN public.transactions t ON t.id = te.transaction_id
    JOIN public.ledgers l ON l.id = t.ledger_id
    WHERE te.type = 'DEBIT'
      AND te.currency <> e.currency
      AND te.to_currency IS DISTINCT FROM e.currency
),
rated AS (
    SELECT n.id, n.amount,
           COALESCE(
               (SELECT r.rate FROM public.exchange_rates r
                WHERE r.from_currency = n.from_currency AND r.to_currency = n.to_currency
                  AND r.effective_date <= n.date
                  AND (r.user_id IS NULL OR r.user_id = n.user_id)
                ORDER BY r.effective_date DESC, (r.user_id IS NOT NULL) DESC
                LIMIT 1),
               (SELECT ROUND(1 / r.rate, 6) FROM public.exchange_rates r
                WHERE r.from_currency = n.to_currency AND r.to_currency = n.from_currency
                  AND r.effective_date <= n.date
                  AND (r.user_id IS NULL OR r.user_id = n.user_id)
                ORDER BY r.effective_date DESC, (r.user_id IS NOT NULL) DESC
                LIMIT 1)
           ) AS rate
    FROM needs n
)
UPDATE public.transaction_entries te
SET envelope_amount = ROUND(rated.amount * rated.rate, 2)
FROM rated
WHERE te.id = rated.id AND rated.rate IS NOT NULL;

DO $$
DECLARE
    unconverted BIGINT;
BEGIN
    SELECT COUNT(*) INTO unconverted
    FROM public.transaction_entries te
    JOIN public.envelopes e ON e.id = te.envelope_id
    WHERE te.type = 'DEBIT'
      AND te.currency <> e.currency
      AND te.to_currency IS DISTINCT FROM e.currency
      AND te.envelope_amount IS NULL;
    RAISE NOTICE 'V18: % envelope entries have no stored rate into their envelope currency and count toward no envelope until edited', unconverted;
END;
$$;

-- Apply one entry's contribution to both monthly tables for a given period,
-- scaled by p_sign (+1 to add, -1 to remove). The account facets are V13's.
CREATE OR REPLACE FUNCTION public.apply_entry_monthly(
    e public.transaction_entries, p_year INT, p_month INT, p_sign NUMERIC
) RETURNS void AS $$
DECLARE
    envelope_currency VARCHAR;
    envelope_spent NUMERIC;
BEGIN
    -- monthly_account_summary, facet 1 (base currency/amount)
    PERFORM public.apply_monthly_account_delta(
        e.account_id, p_year, p_month, e.currency,
        p_sign * CASE WHEN e.type = 'DEBIT'  THEN e.amount ELSE 0 END,
        p_sign * CASE WHEN e.type = 'CREDIT' THEN e.amount ELSE 0 END);

    -- monthly_account_summary, facet 2 (converted to_currency/to_amount)
    IF e.to_currency IS NOT NULL AND e.to_amount IS NOT NULL THEN
        PERFORM public.apply_monthly_account_delta(
            e.account_id, p_year, p_month, e.to_currency,
            p_sign * CASE WHEN e.type = 'DEBIT'  THEN e.to_amount ELSE 0 END,
            p_sign * CASE WHEN e.type = 'CREDIT' THEN e.to_amount ELSE 0 END);
    END IF;

    -- envelope spent: DEBIT entries tagged with an envelope, in the envelope's currency
    IF e.envelope_id IS NOT NULL AND e.type = 'DEBIT' THEN
        SELECT currency INTO envelope_currency FROM public.envelopes WHERE id = e.envelope_id;
        envelope_spent := CASE
            WHEN e.currency = envelope_currency THEN e.amount
            WHEN e.to_currency = envelope_currency THEN e.to_amount
            ELSE e.envelope_amount
        END;
        IF envelope_spent IS NOT NULL THEN
            PERFORM public.apply_envelope_monthly_delta(
                e.envelope_id, p_year, p_month, envelope_currency, p_sign * envelope_spent);
        END IF;
    END IF;
END;
$$ LANGUAGE plpgsql;

-- Rebuild envelope spending under the new rule.
DELETE FROM public.envelope_monthly_summary;

INSERT INTO public.envelope_monthly_summary
    (envelope_id, period_year, period_month, currency, spent_total)
SELECT envelope_id, period_year, period_month, currency, SUM(spent)
FROM (
    SELECT te.envelope_id,
           EXTRACT(YEAR  FROM t.date)::int AS period_year,
           EXTRACT(MONTH FROM t.date)::int AS period_month,
           e.currency,
           CASE
               WHEN te.currency = e.currency THEN te.amount
               WHEN te.to_currency = e.currency THEN te.to_amount
               ELSE te.envelope_amount
           END AS spent
    FROM public.transaction_entries te
    JOIN public.transactions t ON t.id = te.transaction_id
    JOIN public.envelopes e ON e.id = te.envelope_id
    WHERE te.type = 'DEBIT'
) spending
WHERE spent IS NOT NULL
GROUP BY envelope_id, period_year, period_month, currency;
