-- The provider pairs the daily sweep refreshes: the currency pairs that
-- transactions dated on or after :usedSince converted (an entry into its
-- account's currency, or into its envelope's), whichever ledger they are in.
-- One direction per pair, read either way when converting: the one holding the
-- pair's latest provider rate, so a direction only the inverse ticker serves
-- moves to the ticker's own after one sweep; on a tie, the one quoted above 1,
-- which keeps more precision. Pairs without a provider rate (manual only) are
-- left to their users.
WITH used AS (
    SELECT LEAST(te.currency, te.to_currency) AS currency_a, GREATEST(te.currency, te.to_currency) AS currency_b
    FROM transaction_entries te
    JOIN transactions t ON t.id = te.transaction_id
    WHERE t.date >= :usedSince
      AND te.to_currency IS NOT NULL
      AND te.to_currency <> te.currency
    UNION
    SELECT LEAST(te.currency, e.currency), GREATEST(te.currency, e.currency)
    FROM transaction_entries te
    JOIN transactions t ON t.id = te.transaction_id
    JOIN envelopes e ON e.id = te.envelope_id
    WHERE t.date >= :usedSince
      AND te.envelope_amount IS NOT NULL
),
latest AS (
    SELECT DISTINCT ON (from_currency, to_currency) from_currency, to_currency, effective_date, rate
    FROM exchange_rates
    WHERE user_id IS NULL
    ORDER BY from_currency, to_currency, effective_date DESC
)
SELECT from_currency, to_currency
FROM (
    SELECT DISTINCT ON (u.currency_a, u.currency_b) l.from_currency, l.to_currency
    FROM used u
    JOIN latest l
        ON (l.from_currency = u.currency_a AND l.to_currency = u.currency_b)
        OR (l.from_currency = u.currency_b AND l.to_currency = u.currency_a)
    ORDER BY u.currency_a, u.currency_b, l.effective_date DESC, (l.rate >= 1) DESC
) pairs
ORDER BY from_currency, to_currency
