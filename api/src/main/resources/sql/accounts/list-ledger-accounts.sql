-- A page of the ledger's accounts, each with its balance aggregated over its
-- whole subtree.
WITH RECURSIVE account_tree AS (
    -- Base case: each account includes itself
    SELECT id, id as root_id
    FROM accounts
    WHERE ledger_id = :ledgerId

    UNION

    -- Recursive case: find children and link them to the same root
    SELECT a.id, at.root_id
    FROM accounts a
    INNER JOIN account_tree at ON a.parent_account_id = at.id
    WHERE a.ledger_id = :ledgerId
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
    a.ledger_id = :ledgerId
GROUP BY a.id, a.ledger_id, a.parent_account_id, a.slug, a.name, a.description,
         a.currency, a.type, a.status, a.created_at
ORDER BY a.name
OFFSET :offset
LIMIT :limit
