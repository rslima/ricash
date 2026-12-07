-- Every entry of the ledger's transactions, oldest first. TransactionJdbcRepository
-- splices the optional account and date predicates in at the marker comment.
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
       /* optional filters */
    ) t
LEFT JOIN transaction_entries te ON t.id = te.transaction_id
LEFT JOIN accounts a ON te.account_id = a.id
LEFT JOIN instruments i ON te.instrument_id = i.id
ORDER BY t.date ASC, t.created_at ASC, t.id ASC, te.id ASC
