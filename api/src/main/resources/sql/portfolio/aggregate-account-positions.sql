-- Per instrument: DEBIT entries increase quantity (buys), CREDIT entries
-- decrease it (sells).
SELECT
    te.instrument_id,
    SUM(CASE WHEN te.type = 'DEBIT' THEN te.quantity ELSE 0 END) AS debit_quantity,
    SUM(CASE WHEN te.type = 'CREDIT' THEN te.quantity ELSE 0 END) AS credit_quantity,
    SUM(CASE WHEN te.type = 'DEBIT' THEN COALESCE(te.to_amount, te.amount) ELSE 0 END) AS debit_amount,
    SUM(CASE WHEN te.type = 'CREDIT' THEN COALESCE(te.to_amount, te.amount) ELSE 0 END) AS credit_amount
FROM transaction_entries te
JOIN transactions t ON te.transaction_id = t.id
WHERE t.ledger_id = :ledgerId
  AND te.instrument_id IS NOT NULL
  AND te.account_id = :accountId
GROUP BY te.instrument_id
