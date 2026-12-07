-- Number of transactions in [:periodStart, :periodEnd) touching :accountId or
-- any of its descendants.
WITH RECURSIVE account_tree AS (
    SELECT id FROM accounts
    WHERE id = :accountId AND ledger_id = :ledgerId

    UNION

    SELECT a.id FROM accounts a
    INNER JOIN account_tree at ON a.parent_account_id = at.id
    WHERE a.ledger_id = :ledgerId
)
SELECT COUNT(DISTINCT t.id) FROM transactions t
INNER JOIN transaction_entries te ON t.id = te.transaction_id
WHERE t.ledger_id = :ledgerId
  AND te.account_id IN (SELECT id FROM account_tree)
  AND t.date >= :periodStart
  AND t.date < :periodEnd
