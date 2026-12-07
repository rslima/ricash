SELECT
    e.id,
    e.ledger_id,
    e.parent_envelope_id,
    e.name,
    e.description,
    e.currency,
    e.type,
    e.status,
    e.created_at
FROM
    envelopes e
WHERE
    e.ledger_id = :ledgerId
ORDER BY e.type, e.name
OFFSET :offset
LIMIT :limit
