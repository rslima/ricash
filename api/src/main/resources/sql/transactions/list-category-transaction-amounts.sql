-- Per transaction in [:periodStart, :periodEnd), the sum of only those entries
-- whose account is :accountId or one of its descendants. Entries of type
-- :positiveType count positive, the others negative; amounts are taken in the
-- root account's currency (converted amount first, else the original).
WITH RECURSIVE account_tree AS (
    SELECT id, currency FROM accounts
    WHERE id = :accountId AND ledger_id = :ledgerId

    UNION

    SELECT a.id, a.currency FROM accounts a
    INNER JOIN account_tree at ON a.parent_account_id = at.id
    WHERE a.ledger_id = :ledgerId
),
root_account AS (
    SELECT currency FROM accounts
    WHERE id = :accountId AND ledger_id = :ledgerId
)
SELECT
    t.id AS id,
    t.date,
    t.description,
    t.created_at,
    SUM(
        (CASE WHEN te.type = :positiveType THEN 1 ELSE -1 END) *
        (CASE
            WHEN te.to_currency = (SELECT currency FROM root_account) THEN te.to_amount
            WHEN te.currency = (SELECT currency FROM root_account) THEN te.amount
            ELSE 0
        END)
    ) AS amount
FROM transactions t
INNER JOIN transaction_entries te ON t.id = te.transaction_id
WHERE t.ledger_id = :ledgerId
  AND te.account_id IN (SELECT id FROM account_tree)
  AND t.date >= :periodStart
  AND t.date < :periodEnd
GROUP BY t.id, t.date, t.description, t.created_at
ORDER BY t.date DESC, t.created_at DESC
OFFSET :offset LIMIT :limit
