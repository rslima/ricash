-- Single-envelope variant of find-monthly-activity-by-ledger.sql.
SELECT envelope_id, period_year, period_month,
       SUM(allocated) AS allocated, SUM(spent) AS spent
FROM (
    SELECT envelope_id, period_year, period_month,
           allocated_amount AS allocated, 0::numeric AS spent
    FROM envelope_allocations
    WHERE envelope_id = :envelopeId
    UNION ALL
    SELECT envelope_id, period_year, period_month,
           0::numeric, spent_total
    FROM envelope_monthly_summary
    WHERE envelope_id = :envelopeId
) activity
WHERE period_year >= 2020
  AND (period_year, period_month) <= (:year, :month)
GROUP BY envelope_id, period_year, period_month
ORDER BY period_year, period_month
