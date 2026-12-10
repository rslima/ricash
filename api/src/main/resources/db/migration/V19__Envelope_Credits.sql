-- Credit entries tagged with an envelope count toward it, by the envelope's type.
--
-- Until now only DEBIT entries counted, so a refund (a CREDIT to an expense
-- account, tagged with its envelope) never lowered the envelope's spending,
-- and an income envelope's "received" never saw the income (CREDITs to the
-- income account it is mapped to).
--
-- envelope_monthly_summary now keeps both sides, each in the envelope's
-- currency by the V18 rule (original amount, else to_amount, else
-- envelope_amount):
--   spent_total   the DEBIT entries' total (the name predates credits; it is
--                 kept so the old container's reads work during a deploy)
--   credit_total  the CREDIT entries' total
-- The activity queries net them by envelope type: an EXPENSE envelope spends
-- debits minus credits, an INCOME envelope receives credits minus debits.
-- Keeping both sides, not a signed net, keeps the totals right when an
-- envelope's type changes.
--
-- CREDIT entries now get envelope_amount too, backfilled here like V18 did
-- for DEBIT entries (same rate rules); a NOTICE counts the ones left without
-- a stored rate, which count toward no envelope until edited.
--
-- During a deploy the old container reads spent_total alone (debits, as
-- before) and computes no envelope_amount for a CREDIT entry; such an entry
-- needing a conversion counts toward no envelope until edited.

ALTER TABLE public.envelope_monthly_summary
    ADD COLUMN credit_total NUMERIC(20, 2) NOT NULL DEFAULT 0;

COMMENT ON COLUMN public.envelope_monthly_summary.spent_total IS
    'Total of the DEBIT entries tagged with the envelope, in its currency (V19: not net of credits)';
COMMENT ON COLUMN public.envelope_monthly_summary.credit_total IS
    'Total of the CREDIT entries tagged with the envelope, in its currency';

-- Backfill, under the V18 trigger function, which ignores CREDIT entries for
-- envelopes: the update's account deltas cancel out.
WITH needs AS (
    SELECT te.id, te.amount, te.currency AS from_currency, e.currency AS to_currency,
           t.date, l.user_id
    FROM public.transaction_entries te
    JOIN public.envelopes e ON e.id = te.envelope_id
    JOIN public.transactions t ON t.id = te.transaction_id
    JOIN public.ledgers l ON l.id = t.ledger_id
    WHERE te.type = 'CREDIT'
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
    WHERE te.type = 'CREDIT'
      AND te.currency <> e.currency
      AND te.to_currency IS DISTINCT FROM e.currency
      AND te.envelope_amount IS NULL;
    RAISE NOTICE 'V19: % envelope credit entries have no stored rate into their envelope currency and count toward no envelope until edited', unconverted;
END;
$$;

CREATE FUNCTION public.apply_envelope_monthly_delta(
    p_envelope_id VARCHAR, p_year INT, p_month INT, p_currency VARCHAR,
    p_debit NUMERIC, p_credit NUMERIC
) RETURNS void AS $$
BEGIN
    IF p_envelope_id IS NULL OR p_currency IS NULL OR (p_debit = 0 AND p_credit = 0) THEN
        RETURN;
    END IF;
    INSERT INTO public.envelope_monthly_summary
        (envelope_id, period_year, period_month, currency, spent_total, credit_total)
    VALUES (p_envelope_id, p_year, p_month, p_currency, p_debit, p_credit)
    ON CONFLICT (envelope_id, period_year, period_month, currency) DO UPDATE
        SET spent_total  = public.envelope_monthly_summary.spent_total  + EXCLUDED.spent_total,
            credit_total = public.envelope_monthly_summary.credit_total + EXCLUDED.credit_total;
END;
$$ LANGUAGE plpgsql;

-- Apply one entry's contribution to both monthly tables for a given period,
-- scaled by p_sign (+1 to add, -1 to remove). The account facets are V13's.
CREATE OR REPLACE FUNCTION public.apply_entry_monthly(
    e public.transaction_entries, p_year INT, p_month INT, p_sign NUMERIC
) RETURNS void AS $$
DECLARE
    envelope_currency VARCHAR;
    envelope_value NUMERIC;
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

    -- envelope_monthly_summary: every entry tagged with an envelope, in the envelope's currency
    IF e.envelope_id IS NOT NULL THEN
        SELECT currency INTO envelope_currency FROM public.envelopes WHERE id = e.envelope_id;
        envelope_value := CASE
            WHEN e.currency = envelope_currency THEN e.amount
            WHEN e.to_currency = envelope_currency THEN e.to_amount
            ELSE e.envelope_amount
        END;
        IF envelope_value IS NOT NULL THEN
            PERFORM public.apply_envelope_monthly_delta(
                e.envelope_id, p_year, p_month, envelope_currency,
                p_sign * CASE WHEN e.type = 'DEBIT'  THEN envelope_value ELSE 0 END,
                p_sign * CASE WHEN e.type = 'CREDIT' THEN envelope_value ELSE 0 END);
        END IF;
    END IF;
END;
$$ LANGUAGE plpgsql;

-- The debit-only helper is no longer called.
DROP FUNCTION public.apply_envelope_monthly_delta(VARCHAR, INT, INT, VARCHAR, NUMERIC);

-- Rebuild under the new rule.
DELETE FROM public.envelope_monthly_summary;

INSERT INTO public.envelope_monthly_summary
    (envelope_id, period_year, period_month, currency, spent_total, credit_total)
SELECT envelope_id, period_year, period_month, currency,
       SUM(CASE WHEN type = 'DEBIT'  THEN value ELSE 0 END),
       SUM(CASE WHEN type = 'CREDIT' THEN value ELSE 0 END)
FROM (
    SELECT te.envelope_id,
           EXTRACT(YEAR  FROM t.date)::int AS period_year,
           EXTRACT(MONTH FROM t.date)::int AS period_month,
           e.currency,
           te.type,
           CASE
               WHEN te.currency = e.currency THEN te.amount
               WHEN te.to_currency = e.currency THEN te.to_amount
               ELSE te.envelope_amount
           END AS value
    FROM public.transaction_entries te
    JOIN public.transactions t ON t.id = te.transaction_id
    JOIN public.envelopes e ON e.id = te.envelope_id
) tagged
WHERE value IS NOT NULL
GROUP BY envelope_id, period_year, period_month, currency;
