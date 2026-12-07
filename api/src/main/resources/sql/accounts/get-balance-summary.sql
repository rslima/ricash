-- Net balance per currency over the ledger's leaf ASSET and LIABILITY accounts.
SELECT
    a.currency,
    COALESCE(
        SUM(bs.debit_total) - SUM(bs.credit_total),
        0
    ) AS net_balance
FROM accounts a
LEFT JOIN account_balance_summary bs ON bs.account_id = a.id AND bs.currency = a.currency
WHERE a.ledger_id = :ledgerId
  AND a.type IN ('ASSET', 'LIABILITY')
  AND NOT EXISTS (
      SELECT 1 FROM accounts c
      WHERE c.parent_account_id = a.id AND c.ledger_id = :ledgerId
  )
GROUP BY a.currency
