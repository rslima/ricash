-- Every account of the ledgers in :ledgerIds with its balance aggregated over
-- its whole subtree, for a page of ledgers in one query. The recursion carries
-- ledger_id and only follows children of the same ledger, so each subtree
-- stays within its ledger.
WITH RECURSIVE account_tree AS (
    SELECT id, id AS root_id, ledger_id
    FROM accounts
    WHERE ledger_id IN (:ledgerIds)

    UNION

    SELECT a.id, at.root_id, at.ledger_id
    FROM accounts a
    INNER JOIN account_tree at ON a.parent_account_id = at.id AND a.ledger_id = at.ledger_id
)
SELECT
    a.id,
    a.ledger_id,
    a.parent_account_id,
    a.slug,
    a.name,
    a.description,
    a.currency,
    a.type,
    a.status,
    -- Debits increase ASSET and EXPENSE accounts, credits every other type
    COALESCE(
        CASE
            WHEN a.type IN ('ASSET', 'EXPENSE') THEN
                SUM(bs.debit_total) - SUM(bs.credit_total)
            ELSE
                SUM(bs.credit_total) - SUM(bs.debit_total)
        END,
        0
    ) AS balance,
    a.created_at
FROM
    accounts a
LEFT JOIN
    account_tree at ON at.root_id = a.id
LEFT JOIN
    account_balance_summary bs ON bs.account_id = at.id AND bs.currency = a.currency
WHERE
    a.ledger_id IN (:ledgerIds)
GROUP BY a.id, a.ledger_id, a.parent_account_id, a.slug, a.name, a.description,
         a.currency, a.type, a.status, a.created_at
