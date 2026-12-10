package com.rslima.ricash.testsupport;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Shared raw-SQL fixtures for Testcontainers integration tests. Inserts bypass
 * the repositories on purpose so tests can seed state independently of the
 * code under test. Slugs are derived from names (lowercased, spaces to dashes).
 */
public class DbFixtures {

    private final JdbcClient jdbcClient;

    public DbFixtures(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /**
     * Deletes all user-scoped rows in FK-safe order. Users' manual exchange
     * rates go with their user (ON DELETE CASCADE); the shared provider rates
     * are left alone.
     */
    public void cleanAll() {
        jdbcClient.sql("DELETE FROM transaction_entries").update();
        jdbcClient.sql("DELETE FROM transactions").update();
        jdbcClient.sql("DELETE FROM envelope_allocations").update();
        jdbcClient.sql("DELETE FROM envelope_account_mappings").update();
        jdbcClient.sql("DELETE FROM envelopes").update();
        jdbcClient.sql("DELETE FROM instrument_prices").update();
        jdbcClient.sql("DELETE FROM instruments").update();
        jdbcClient.sql("DELETE FROM accounts").update();
        jdbcClient.sql("DELETE FROM ledgers").update();
        jdbcClient.sql("DELETE FROM users").update();
    }

    /**
     * A ledger with a row in every table that hangs off a ledger: nested
     * accounts, an envelope tree with an allocation and an account mapping, an
     * instrument with a price, and transactions with a converted entry, an
     * envelope entry and an instrument entry (the triggers fill the summary
     * tables). Every id starts with {@code ledgerId}.
     */
    public void insertLedgerWithEverything(String ledgerId, String userId, String name) {
        final var p = ledgerId + "-";
        insertLedger(ledgerId, userId, name, "BRL");
        insertAccount(p + "assets", ledgerId, null, "Assets", "BRL", "ASSET");
        insertAccount(p + "checking", ledgerId, p + "assets", "Checking", "BRL", "ASSET");
        insertAccount(p + "dollars", ledgerId, p + "assets", "Dollars", "USD", "ASSET");
        insertAccount(p + "food", ledgerId, null, "Food", "BRL", "EXPENSE");
        insertEnvelope(p + "living", ledgerId, "Living", "BRL");
        insertEnvelope(p + "groceries", ledgerId, "Groceries", "BRL");
        jdbcClient.sql("UPDATE envelopes SET parent_envelope_id = :parent WHERE id = :id")
                .param("parent", p + "living")
                .param("id", p + "groceries")
                .update();
        insertEnvelopeAllocation(p + "groceries", 2026, 7, "500.00");
        insertEnvelopeAccountMapping(p + "groceries", p + "food");
        insertInstrument(p + "vale", ledgerId, "VALE3", "Vale ON", "STOCK", "BRL");
        insertInstrumentPrice(p + "vale-price", p + "vale", "60.00", LocalDate.of(2026, 7, 1));

        insertTransaction(p + "groceries-tx", ledgerId, "Groceries", LocalDate.of(2026, 7, 14));
        insertEntry(p + "groceries-tx", p + "food", "100.00", "DEBIT", "BRL", null, null, p + "groceries");
        insertEntry(p + "groceries-tx", p + "checking", "100.00", "CREDIT", "BRL");
        insertTransaction(p + "exchange-tx", ledgerId, "Exchange", LocalDate.of(2026, 7, 15));
        insertEntry(p + "exchange-tx", p + "checking", "20.00", "DEBIT", "USD", "110.00", "BRL");
        insertEntry(p + "exchange-tx", p + "dollars", "20.00", "CREDIT", "USD");
        insertTransaction(p + "buy-tx", ledgerId, "Buy", LocalDate.of(2026, 7, 16));
        insertInstrumentEntry(p + "buy-tx", p + "assets", "600.00", "DEBIT", "BRL", p + "vale", "10");
        insertEntry(p + "buy-tx", p + "checking", "600.00", "CREDIT", "BRL");
    }

    /** Rows per table that belong to the ledger, for every table that hangs off a ledger. */
    public Map<String, Long> countRowsOfLedger(String ledgerId) {
        final var counts = new LinkedHashMap<String, Long>();
        final Map<String, String> queries = new LinkedHashMap<>();
        queries.put("accounts", "SELECT COUNT(*) FROM accounts WHERE ledger_id = :ledgerId");
        queries.put("transactions", "SELECT COUNT(*) FROM transactions WHERE ledger_id = :ledgerId");
        queries.put("transaction_entries", """
                SELECT COUNT(*) FROM transaction_entries te JOIN transactions t ON t.id = te.transaction_id
                WHERE t.ledger_id = :ledgerId""");
        queries.put("envelopes", "SELECT COUNT(*) FROM envelopes WHERE ledger_id = :ledgerId");
        queries.put("envelope_allocations", """
                SELECT COUNT(*) FROM envelope_allocations ea JOIN envelopes e ON e.id = ea.envelope_id
                WHERE e.ledger_id = :ledgerId""");
        queries.put("envelope_account_mappings", """
                SELECT COUNT(*) FROM envelope_account_mappings m JOIN envelopes e ON e.id = m.envelope_id
                WHERE e.ledger_id = :ledgerId""");
        queries.put("envelope_monthly_summary", """
                SELECT COUNT(*) FROM envelope_monthly_summary s JOIN envelopes e ON e.id = s.envelope_id
                WHERE e.ledger_id = :ledgerId""");
        queries.put("instruments", "SELECT COUNT(*) FROM instruments WHERE ledger_id = :ledgerId");
        queries.put("instrument_prices", """
                SELECT COUNT(*) FROM instrument_prices ip JOIN instruments i ON i.id = ip.instrument_id
                WHERE i.ledger_id = :ledgerId""");
        queries.put("account_balance_summary", """
                SELECT COUNT(*) FROM account_balance_summary s JOIN accounts a ON a.id = s.account_id
                WHERE a.ledger_id = :ledgerId""");
        queries.put("monthly_account_summary", """
                SELECT COUNT(*) FROM monthly_account_summary s JOIN accounts a ON a.id = s.account_id
                WHERE a.ledger_id = :ledgerId""");
        queries.forEach((table, sql) -> counts.put(table,
                jdbcClient.sql(sql).param("ledgerId", ledgerId).query(Long.class).single()));
        return counts;
    }

    public void insertUser(String id) {
        jdbcClient.sql("INSERT INTO users (id) VALUES (:id)").param("id", id).update();
    }

    public void insertLedger(String id, String userId, String name, String currency) {
        insertLedger(id, userId, name, null, currency);
    }

    public void insertLedger(String id, String userId, String name, String description, String currency) {
        jdbcClient.sql("""
                        INSERT INTO ledgers (id, user_id, slug, name, description, currency, created_at)
                        VALUES (:id, :userId, :slug, :name, :description, :currency, :createdAt)
                        """)
                .param("id", id)
                .param("userId", userId)
                .param("slug", slugify(name))
                .param("name", name)
                .param("description", description)
                .param("currency", currency)
                .param("createdAt", Timestamp.from(Instant.now()))
                .update();
    }

    public void insertAccount(String id, String ledgerId, String parentAccountId, String name, String currency, String type) {
        insertAccount(id, ledgerId, parentAccountId, name, null, currency, type, "ACTIVE");
    }

    public void insertAccount(String id, String ledgerId, String parentAccountId, String name, String description,
                              String currency, String type, String status) {
        jdbcClient.sql("""
                        INSERT INTO accounts (id, ledger_id, parent_account_id, slug, name, description, currency, type, status, created_at)
                        VALUES (:id, :ledgerId, :parentAccountId, :slug, :name, :description, :currency, :type, :status, :createdAt)
                        """)
                .param("id", id)
                .param("ledgerId", ledgerId)
                .param("parentAccountId", parentAccountId)
                .param("slug", slugify(name))
                .param("name", name)
                .param("description", description)
                .param("currency", currency)
                .param("type", type)
                .param("status", status)
                .param("createdAt", Timestamp.from(Instant.now()))
                .update();
    }

    public void insertTransaction(String id, String ledgerId, String description, LocalDate date) {
        jdbcClient.sql("""
                        INSERT INTO transactions (id, ledger_id, description, date, created_at)
                        VALUES (:id, :ledgerId, :description, :date, :createdAt)
                        """)
                .param("id", id)
                .param("ledgerId", ledgerId)
                .param("description", description)
                .param("date", Date.valueOf(date))
                .param("createdAt", Timestamp.from(Instant.now()))
                .update();
    }

    public void insertEntry(String transactionId, String accountId, String amount, String type, String currency) {
        insertEntry(transactionId, accountId, amount, type, currency, null, null, null);
    }

    public void insertEntry(String transactionId, String accountId, String amount, String type,
                            String currency, String toAmount, String toCurrency) {
        insertEntry(transactionId, accountId, amount, type, currency, toAmount, toCurrency, null);
    }

    public void insertEntry(String transactionId, String accountId, String amount, String type,
                            String currency, String toAmount, String toCurrency, String envelopeId) {
        insertEntry(transactionId, accountId, amount, type, currency, toAmount, toCurrency, envelopeId, null);
    }

    /** {@code envelopeAmount}: the amount in the envelope's currency, when neither side is in it (V18). */
    public void insertEntry(String transactionId, String accountId, String amount, String type,
                            String currency, String toAmount, String toCurrency, String envelopeId,
                            String envelopeAmount) {
        jdbcClient.sql("""
                        INSERT INTO transaction_entries (id, transaction_id, account_id, amount, type, currency, to_amount, to_currency, envelope_id, envelope_amount)
                        VALUES (:id, :transactionId, :accountId, :amount, :type, :currency, :toAmount, :toCurrency, :envelopeId, :envelopeAmount)
                        """)
                .param("id", UUID.randomUUID().toString())
                .param("transactionId", transactionId)
                .param("accountId", accountId)
                .param("amount", new BigDecimal(amount))
                .param("type", type)
                .param("currency", currency)
                .param("toAmount", toAmount != null ? new BigDecimal(toAmount) : null)
                .param("toCurrency", toCurrency)
                .param("envelopeId", envelopeId)
                .param("envelopeAmount", envelopeAmount != null ? new BigDecimal(envelopeAmount) : null)
                .update();
    }

    public void insertInstrumentEntry(String transactionId, String accountId, String amount, String type,
                                      String currency, String instrumentId, String quantity) {
        jdbcClient.sql("""
                        INSERT INTO transaction_entries (id, transaction_id, account_id, amount, type, currency, instrument_id, quantity)
                        VALUES (:id, :transactionId, :accountId, :amount, :type, :currency, :instrumentId, :quantity)
                        """)
                .param("id", UUID.randomUUID().toString())
                .param("transactionId", transactionId)
                .param("accountId", accountId)
                .param("amount", new BigDecimal(amount))
                .param("type", type)
                .param("currency", currency)
                .param("instrumentId", instrumentId)
                .param("quantity", new BigDecimal(quantity))
                .update();
    }

    public void insertEnvelope(String id, String ledgerId, String name, String currency) {
        insertEnvelope(id, ledgerId, name, currency, "EXPENSE");
    }

    public void insertEnvelope(String id, String ledgerId, String name, String currency, String type) {
        jdbcClient.sql("""
                        INSERT INTO envelopes (id, ledger_id, parent_envelope_id, name, description, currency, type, status, created_at)
                        VALUES (:id, :ledgerId, null, :name, null, :currency, :type, 'ACTIVE', :createdAt)
                        """)
                .param("id", id)
                .param("ledgerId", ledgerId)
                .param("name", name)
                .param("currency", currency)
                .param("type", type)
                .param("createdAt", Timestamp.from(Instant.now()))
                .update();
    }

    public void insertEnvelopeAllocation(String envelopeId, int year, int month, String allocatedAmount) {
        jdbcClient.sql("""
                        INSERT INTO envelope_allocations (id, envelope_id, period_year, period_month, allocated_amount)
                        VALUES (:id, :envelopeId, :year, :month, :allocatedAmount)
                        """)
                .param("id", UUID.randomUUID().toString())
                .param("envelopeId", envelopeId)
                .param("year", year)
                .param("month", month)
                .param("allocatedAmount", new BigDecimal(allocatedAmount))
                .update();
    }

    public void insertEnvelopeAccountMapping(String envelopeId, String accountId) {
        jdbcClient.sql("""
                        INSERT INTO envelope_account_mappings (id, envelope_id, account_id)
                        VALUES (:id, :envelopeId, :accountId)
                        """)
                .param("id", UUID.randomUUID().toString())
                .param("envelopeId", envelopeId)
                .param("accountId", accountId)
                .update();
    }

    public void insertInstrument(String id, String ledgerId, String symbol, String name, String type, String currency) {
        insertInstrument(id, ledgerId, symbol, name, type, currency, null, "ACTIVE");
    }

    public void insertInstrument(String id, String ledgerId, String symbol, String name, String type, String currency,
                                 String isin, String status) {
        jdbcClient.sql("""
                        INSERT INTO instruments (id, ledger_id, symbol, name, type, currency, isin, status, created_at)
                        VALUES (:id, :ledgerId, :symbol, :name, :type, :currency, :isin, :status, :createdAt)
                        """)
                .param("id", id)
                .param("ledgerId", ledgerId)
                .param("symbol", symbol)
                .param("name", name)
                .param("type", type)
                .param("currency", currency)
                .param("isin", isin)
                .param("status", status)
                .param("createdAt", Timestamp.from(Instant.now()))
                .update();
    }

    public void insertInstrumentPrice(String id, String instrumentId, String price, LocalDate effectiveDate) {
        jdbcClient.sql("""
                        INSERT INTO instrument_prices (id, instrument_id, price, effective_date, source, created_at)
                        VALUES (:id, :instrumentId, :price, :effectiveDate, 'MANUAL', :createdAt)
                        """)
                .param("id", id)
                .param("instrumentId", instrumentId)
                .param("price", new BigDecimal(price))
                .param("effectiveDate", Date.valueOf(effectiveDate))
                .param("createdAt", Timestamp.from(Instant.now()))
                .update();
    }

    /** A provider rate, shared by every user. */
    public void insertProviderExchangeRate(String id, String from, String to, String rate, LocalDate effectiveDate) {
        insertExchangeRate(id, null, from, to, rate, effectiveDate);
    }

    /** One user's manual rate. */
    public void insertManualExchangeRate(String id, String userId, String from, String to, String rate,
                                         LocalDate effectiveDate) {
        insertExchangeRate(id, userId, from, to, rate, effectiveDate);
    }

    private void insertExchangeRate(String id, String userId, String from, String to, String rate,
                                    LocalDate effectiveDate) {
        jdbcClient.sql("""
                        INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, created_at, user_id)
                        VALUES (:id, :from, :to, :rate, :effectiveDate, :source, :createdAt, :userId)
                        """)
                .param("id", id)
                .param("from", from)
                .param("to", to)
                .param("rate", new BigDecimal(rate))
                .param("effectiveDate", Date.valueOf(effectiveDate))
                .param("source", userId == null ? "EXTERNAL_API" : "MANUAL")
                .param("createdAt", Timestamp.from(Instant.now()))
                .param("userId", userId, Types.VARCHAR)
                .update();
    }

    private static String slugify(String name) {
        return name.toLowerCase().replaceAll("\\s+", "-");
    }
}
