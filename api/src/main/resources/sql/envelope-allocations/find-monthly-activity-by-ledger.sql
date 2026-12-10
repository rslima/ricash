-- Allocated and spent per envelope and month, up to :year/:month, for every
-- envelope of the ledger. EnvelopeServiceBean folds these rows into rollover
-- balances (semantics pinned by EnvelopeRolloverGoldenTest, incl. the 2020 floor).
-- Allocations are in the envelope's currency, and since V18 so is every
-- spending row; the currency match only guards against anything else.
-- "spent" nets the tagged entries by envelope type (V19): an EXPENSE envelope
-- spends debits minus credits (refunds), an INCOME envelope receives credits
-- minus debits.
SELECT envelope_id, period_year, period_month,
       SUM(allocated) AS allocated, SUM(spent) AS spent
FROM (
    SELECT ea.envelope_id, ea.period_year, ea.period_month,
           ea.allocated_amount AS allocated, 0::numeric AS spent
    FROM envelope_allocations ea
    JOIN envelopes e ON e.id = ea.envelope_id
    WHERE e.ledger_id = :ledgerId
    UNION ALL
    SELECT ems.envelope_id, ems.period_year, ems.period_month,
           0::numeric,
           CASE WHEN e.type = 'INCOME' THEN ems.credit_total - ems.spent_total
                ELSE ems.spent_total - ems.credit_total END
    FROM envelope_monthly_summary ems
    JOIN envelopes e ON e.id = ems.envelope_id
    WHERE e.ledger_id = :ledgerId AND ems.currency = e.currency
) activity
WHERE period_year >= 2020
  AND (period_year, period_month) <= (:year, :month)
GROUP BY envelope_id, period_year, period_month
ORDER BY envelope_id, period_year, period_month
