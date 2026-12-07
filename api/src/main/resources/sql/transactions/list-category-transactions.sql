-- A page of the transactions in [:periodStart, :periodEnd) touching
-- :accountId or any of its descendants, one row per entry.
WITH RECURSIVE account_tree AS (
    SELECT id FROM accounts
    WHERE id = :accountId AND ledger_id = :ledgerId

    UNION

    SELECT a.id FROM accounts a
    INNER JOIN account_tree at ON a.parent_account_id = at.id
    WHERE a.ledger_id = :ledgerId
)
SELECT
    t.id AS transaction_id,
    t.date,
    t.description,
    t.created_at,
    te.id AS entry_id,
    te.account_id,
    a.name AS account_name,
    te.amount,
    te.type,
    te.currency,
    te.to_amount,
    te.to_currency,
    te.instrument_id,
    te.quantity,
    i.symbol AS instrument_symbol,
    te.envelope_id
FROM
    (SELECT DISTINCT t.* FROM transactions t
     INNER JOIN transaction_entries te ON t.id = te.transaction_id
     WHERE t.ledger_id = :ledgerId
       AND te.account_id IN (SELECT id FROM account_tree)
       AND t.date >= :periodStart
       AND t.date < :periodEnd
     ORDER BY t.date DESC, t.created_at DESC
     OFFSET :offset LIMIT :limit) t
LEFT JOIN transaction_entries te ON t.id = te.transaction_id
LEFT JOIN accounts a ON te.account_id = a.id
LEFT JOIN instruments i ON te.instrument_id = i.id
ORDER BY t.date DESC, t.created_at DESC
