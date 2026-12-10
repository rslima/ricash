-- The month's income per currency: CREDIT entries to INCOME accounts, in the
-- converted amount when there is one, so in the account's currency.
SELECT COALESCE(te.to_currency, te.currency) AS currency,
       SUM(COALESCE(te.to_amount, te.amount)) AS total
FROM transaction_entries te
JOIN transactions t ON te.transaction_id = t.id
JOIN accounts a ON te.account_id = a.id
WHERE a.ledger_id = :ledgerId
  AND a.type = 'INCOME'
  AND te.type = 'CREDIT'
  AND t.date >= :periodStart
  AND t.date < :periodEnd
GROUP BY COALESCE(te.to_currency, te.currency)
