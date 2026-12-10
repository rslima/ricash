-- Single-envelope variant of find-monthly-activity-by-ledger.sql.
SELECT envelope_id, period_year, period_month,
       SUM(allocated) AS allocated, SUM(spent) AS spent
FROM (
    SELECT envelope_id, period_year, period_month,
           allocated_amount AS allocated, 0::numeric AS spent
    FROM envelope_allocations
    WHERE envelope_id = :envelopeId
    UNION ALL
    SELECT ems.envelope_id, ems.period_year, ems.period_month,
           0::numeric,
           CASE WHEN e.type = 'INCOME' THEN ems.credit_total - ems.spent_total
                ELSE ems.spent_total - ems.credit_total END
    FROM envelope_monthly_summary ems
    JOIN envelopes e ON e.id = ems.envelope_id
    WHERE ems.envelope_id = :envelopeId AND ems.currency = e.currency
) activity
WHERE period_year >= 2020
  AND (period_year, period_month) <= (:year, :month)
GROUP BY envelope_id, period_year, period_month
ORDER BY period_year, period_month
