-- Overwrites a provider rate in place. The guard keeps the statement to
-- provider rows whatever id it is given.
UPDATE exchange_rates
SET rate = :rate
WHERE id = :id
  AND source = 'EXTERNAL_API'
