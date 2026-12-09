-- Overwrites a provider rate in place. The source guard keeps a rate the user
-- replaced by hand (now MANUAL) since it was read untouched.
UPDATE exchange_rates
SET rate = :rate
WHERE id = :id
  AND source = 'EXTERNAL_API'
