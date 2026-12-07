-- Signed balance (debit positive) of each account in :accountIds, in the
-- account's own currency. TransactionJdbcRepository splices the optional
-- date predicate in at the marker comment.
SELECT
    te.account_id,
    SUM(
        (CASE WHEN te.type = 'DEBIT' THEN 1 ELSE -1 END) *
        (CASE
            WHEN te.to_currency = a.currency THEN te.to_amount
            WHEN te.currency = a.currency THEN te.amount
            ELSE 0
        END)
    ) AS balance
FROM transactions t
INNER JOIN transaction_entries te ON t.id = te.transaction_id
INNER JOIN accounts a ON te.account_id = a.id
WHERE t.ledger_id = :ledgerId
  AND te.account_id IN (:accountIds)
  /* optional filters */
GROUP BY te.account_id
