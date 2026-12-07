-- Income is CREDIT entries to INCOME accounts, in the converted amount when
-- there is one.
SELECT COALESCE(SUM(
    CASE
        WHEN te.to_amount IS NOT NULL THEN te.to_amount
        ELSE te.amount
    END
), 0)
FROM transaction_entries te
JOIN transactions t ON te.transaction_id = t.id
JOIN accounts a ON te.account_id = a.id
WHERE a.ledger_id = :ledgerId
  AND a.type = 'INCOME'
  AND te.type = 'CREDIT'
  AND t.date >= :periodStart
  AND t.date < :periodEnd
