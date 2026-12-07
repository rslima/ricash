INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, created_at)
VALUES (:id, :fromCurrency, :toCurrency, :rate, :effectiveDate, :source, :createdAt)
ON CONFLICT (from_currency, to_currency, effective_date)
DO UPDATE SET rate = EXCLUDED.rate, source = EXCLUDED.source
