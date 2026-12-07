-- Income (credits to INCOME accounts) and expenses (debits to EXPENSE
-- accounts) in [:periodStart, :periodEnd), per currency.
SELECT
    COALESCE(te.to_currency, te.currency) AS currency,
    CASE
        WHEN a.type = 'INCOME' AND te.type = 'CREDIT' THEN 'INCOME'
        WHEN a.type = 'EXPENSE' AND te.type = 'DEBIT' THEN 'EXPENSE'
    END AS category,
    SUM(COALESCE(te.to_amount, te.amount)) AS total
FROM transactions t
JOIN transaction_entries te ON t.id = te.transaction_id
JOIN accounts a ON te.account_id = a.id
WHERE t.ledger_id = :ledgerId
  AND t.date >= :periodStart
  AND t.date < :periodEnd
  AND (
      (a.type = 'INCOME' AND te.type = 'CREDIT')
      OR (a.type = 'EXPENSE' AND te.type = 'DEBIT')
  )
GROUP BY COALESCE(te.to_currency, te.currency),
         CASE
             WHEN a.type = 'INCOME' AND te.type = 'CREDIT' THEN 'INCOME'
             WHEN a.type = 'EXPENSE' AND te.type = 'DEBIT' THEN 'EXPENSE'
         END
