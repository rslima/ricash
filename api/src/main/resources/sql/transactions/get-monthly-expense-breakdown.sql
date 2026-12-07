-- Net EXPENSE per account for :year/:month, each account aggregated over its
-- whole subtree from the monthly_account_summary rollup.
WITH RECURSIVE account_tree AS (
    SELECT id, id AS root_id
    FROM accounts
    WHERE ledger_id = :ledgerId

    UNION

    SELECT a.id, at.root_id
    FROM accounts a
    INNER JOIN account_tree at ON a.parent_account_id = at.id
    WHERE a.ledger_id = :ledgerId
)
SELECT
    a.id AS account_id,
    SUM(ms.debit_total) - SUM(ms.credit_total) AS amount
FROM accounts a
INNER JOIN account_tree at ON at.root_id = a.id
INNER JOIN monthly_account_summary ms
    ON ms.account_id = at.id
   AND ms.currency = a.currency
   AND ms.period_year = :year
   AND ms.period_month = :month
WHERE a.ledger_id = :ledgerId
  AND a.type = 'EXPENSE'
GROUP BY a.id
