package com.rslima.ricash.ledgers.transactions;

import com.rslima.ricash.ledgers.DateRanges;
import com.rslima.ricash.ledgers.MonetaryAmount;
import com.rslima.ricash.sql.SqlFiles;

import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import java.util.LinkedHashMap;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;

@RequiredArgsConstructor
public class TransactionJdbcRepository implements TransactionRepository {

    /** Comment in the export and balance queries where the optional predicates are spliced in. */
    private static final String OPTIONAL_FILTERS = "/* optional filters */";

    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;
    private final DateRanges dateRanges;

    record DBTransaction(String id, String ledgerId, LocalDate date, String description, Instant createdAt) {}

    record DBTransactionWithEntry(String transactionId, LocalDate date, String description, Instant createdAt,
                                   String entryId, String accountId, String accountName,
                                   BigDecimal amount, String type, String currency,
                                   BigDecimal toAmount, String toCurrency,
                                   String instrumentId, BigDecimal quantity, String instrumentSymbol,
                                   String envelopeId) {}

    @Override
    public Page<Transaction> listLedgerTransactions(String ledgerId, Pageable pageRequest) {
        final var results = jdbcClient.sql(sqlFiles.load("transactions/list-ledger-transactions.sql"))
                .param("ledgerId", ledgerId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBTransactionWithEntry.class)
                .list();

        final var total = jdbcClient.sql(sqlFiles.load("transactions/count-ledger-transactions.sql"))
                .param("ledgerId", ledgerId)
                .query(Long.class)
                .single();

        final var transactions = groupToTransactions(results);
        return new PageImpl<>(transactions, pageRequest, total);
    }

    @Override
    public Page<Transaction> searchByDescription(String ledgerId, String description, Pageable pageRequest) {
        final var results = jdbcClient.sql(sqlFiles.load("transactions/search-by-description.sql"))
                .param("ledgerId", ledgerId)
                .param("description", containsPattern(description))
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBTransactionWithEntry.class)
                .list();

        final var total = jdbcClient.sql(sqlFiles.load("transactions/count-by-description.sql"))
                .param("ledgerId", ledgerId)
                .param("description", containsPattern(description))
                .query(Long.class)
                .single();

        final var transactions = groupToTransactions(results);
        return new PageImpl<>(transactions, pageRequest, total);
    }

    /**
     * ILIKE pattern matching {@code text} literally anywhere: {@code %},
     * {@code _} and the escape character {@code \} itself (Postgres' default
     * LIKE escape) in user input are escaped instead of acting as wildcards.
     */
    static String containsPattern(String text) {
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    @Override
    public Page<Transaction> listAccountTransactions(String ledgerId, String accountId, Pageable pageRequest) {
        final var results = jdbcClient.sql(sqlFiles.load("transactions/list-account-transactions.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBTransactionWithEntry.class)
                .list();

        final var total = jdbcClient.sql(sqlFiles.load("transactions/count-account-transactions.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .query(Long.class)
                .single();

        final var transactions = groupToTransactions(results);
        return new PageImpl<>(transactions, pageRequest, total);
    }

    @Override
    public Page<Transaction> listCategoryTransactions(String ledgerId, String accountId, int year, int month, Pageable pageRequest) {
        // Collect the target account plus all of its descendants via the
        // parent_account_id tree, then return every transaction in the given
        // month that touches any account in that subtree.
        final var results = jdbcClient.sql(sqlFiles.load("transactions/list-category-transactions.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .param("periodStart", dateRanges.monthStart(year, month))
                .param("periodEnd", dateRanges.monthEnd(year, month))
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBTransactionWithEntry.class)
                .list();

        final var total = jdbcClient.sql(sqlFiles.load("transactions/count-category-transactions.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .param("periodStart", dateRanges.monthStart(year, month))
                .param("periodEnd", dateRanges.monthEnd(year, month))
                .query(Long.class)
                .single();

        final var transactions = groupToTransactions(results);
        return new PageImpl<>(transactions, pageRequest, total);
    }

    record DBCategoryTransactionRow(String id, LocalDate date, String description, BigDecimal amount, Instant createdAt) {}

    @Override
    public Page<CategoryTransaction> listCategoryTransactionAmounts(String ledgerId, String accountId, int year, int month, Pageable pageRequest) {
        // For each transaction touching the category subtree (the account plus
        // all descendants) in the given month, sum ONLY the entries whose
        // account is in the subtree. Sign is keyed off the ROOT account's type
        // (DEBIT positive for EXPENSE, CREDIT positive for INCOME) so values are
        // positive like the report breakdown, and amounts are converted to the
        // root account's currency. The per-transaction sums therefore add up to
        // the category total shown on the report.
        final var root = jdbcClient.sql(sqlFiles.load("transactions/find-category-root-account.sql"))
                .param("accountId", accountId)
                .param("ledgerId", ledgerId)
                .query(DBRootAccount.class)
                .optional();

        if (root.isEmpty()) {
            return new PageImpl<>(List.of(), pageRequest, 0);
        }

        final boolean incomeSign = "INCOME".equals(root.get().type());

        final var rows = jdbcClient.sql(sqlFiles.load("transactions/list-category-transaction-amounts.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .param("positiveType", incomeSign ? "CREDIT" : "DEBIT")
                .param("periodStart", dateRanges.monthStart(year, month))
                .param("periodEnd", dateRanges.monthEnd(year, month))
                .param("offset", pageRequest.getOffset())
                .param("limit", pageRequest.getPageSize())
                .query(DBCategoryTransactionRow.class)
                .list();

        final var total = jdbcClient.sql(sqlFiles.load("transactions/count-category-transactions.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .param("periodStart", dateRanges.monthStart(year, month))
                .param("periodEnd", dateRanges.monthEnd(year, month))
                .query(Long.class)
                .single();

        final var rootCurrency = root.get().currency();
        final var categoryTransactions = rows.stream()
                .map(r -> new CategoryTransaction(r.id(), r.date(), r.description(), r.amount(), rootCurrency, r.createdAt()))
                .toList();

        return new PageImpl<>(categoryTransactions, pageRequest, total);
    }

    record DBRootAccount(String type, String currency) {}

    @Override
    public Optional<Transaction> findById(String ledgerId, String transactionId) {
        final var results = jdbcClient.sql(sqlFiles.load("transactions/find-by-id.sql"))
                .param("ledgerId", ledgerId)
                .param("transactionId", transactionId)
                .query(DBTransactionWithEntry.class)
                .list();

        if (results.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(groupToTransactions(results).getFirst());
    }

    @Override
    public Transaction create(String ledgerId, Transaction transaction) {
        jdbcClient.sql(sqlFiles.load("transactions/create.sql"))
                .param("id", transaction.id())
                .param("ledgerId", ledgerId)
                .param("date", Date.valueOf(transaction.date()))
                .param("description", transaction.description())
                .param("createdAt", Timestamp.from(transaction.createdAt()))
                .update();

        // Insert all entries
        insertEntries(transaction);

        return transaction;
    }

    @Override
    public Transaction update(String ledgerId, Transaction transaction) {
        // Update transaction
        jdbcClient.sql(sqlFiles.load("transactions/update.sql"))
                .param("id", transaction.id())
                .param("ledgerId", ledgerId)
                .param("date", Date.valueOf(transaction.date()))
                .param("description", transaction.description())
                .update();

        // Delete existing entries
        deleteEntries(ledgerId, transaction.id());

        // Insert new entries
        insertEntries(transaction);

        return transaction;
    }

    /** Inserts the transaction's entries: debits first, then credits. */
    private void insertEntries(Transaction transaction) {
        List<TransactionEntry> allEntries = new ArrayList<>();
        allEntries.addAll(transaction.debitEntries());
        allEntries.addAll(transaction.creditEntries());

        for (var entry : allEntries) {
            jdbcClient.sql(sqlFiles.load("transactions/insert-entry.sql"))
                    .param("id", UuidCreator.getTimeOrderedEpoch().toString())
                    .param("transactionId", transaction.id())
                    .param("accountId", entry.accountId())
                    .param("amount", entry.amount().amount())
                    .param("type", entry.type().name())
                    .param("currency", entry.amount().currency())
                    .param("toAmount", entry.convertedAmount() != null ? entry.convertedAmount().amount() : null)
                    .param("toCurrency", entry.convertedAmount() != null ? entry.convertedAmount().currency() : null)
                    .param("instrumentId", entry.instrumentId())
                    .param("quantity", entry.quantity())
                    .param("envelopeId", entry.envelopeId())
                    .param("envelopeAmount", entry.envelopeAmount())
                    .update();
        }
    }

    @Override
    public void delete(String ledgerId, String transactionId) {
        // First delete entries
        deleteEntries(ledgerId, transactionId);

        // Then delete transaction
        jdbcClient.sql(sqlFiles.load("transactions/delete.sql"))
                .param("id", transactionId)
                .param("ledgerId", ledgerId)
                .update();
    }

    /**
     * Deletes a transaction's entries, scoped through the parent transaction's
     * ledger so an id from another ledger can never touch its entries.
     */
    private void deleteEntries(String ledgerId, String transactionId) {
        jdbcClient.sql(sqlFiles.load("transactions/delete-entries.sql"))
                .param("transactionId", transactionId)
                .param("ledgerId", ledgerId)
                .update();
    }

    private List<Transaction> groupToTransactions(List<DBTransactionWithEntry> results) {
        // Use LinkedHashMap to preserve insertion order (which comes from the ORDER BY in SQL)
        return results.stream()
                .collect(groupingBy(
                        r -> new DBTransaction(r.transactionId(), null, r.date(), r.description(), r.createdAt()),
                        LinkedHashMap::new,
                        toList()
                ))
                .entrySet().stream()
                .map(e -> {
                    var dbTransaction = e.getKey();
                    var entries = e.getValue();

                    List<TransactionEntry> debitEntries = entries.stream()
                            .filter(entry -> entry.entryId() != null && "DEBIT".equals(entry.type()))
                            .map(this::toTransactionEntry)
                            .toList();

                    List<TransactionEntry> creditEntries = entries.stream()
                            .filter(entry -> entry.entryId() != null && "CREDIT".equals(entry.type()))
                            .map(this::toTransactionEntry)
                            .toList();

                    return new Transaction(
                            dbTransaction.id(),
                            dbTransaction.date(),
                            dbTransaction.createdAt(),
                            dbTransaction.description(),
                            creditEntries,
                            debitEntries
                    );
                })
                .toList();
    }

    private TransactionEntry toTransactionEntry(DBTransactionWithEntry entry) {
        MonetaryAmount convertedAmount = null;
        if (entry.toAmount() != null && entry.toCurrency() != null) {
            convertedAmount = new MonetaryAmount(entry.toAmount(), entry.toCurrency());
        }

        return new TransactionEntry(
                entry.accountId(),
                TransactionEntryType.valueOf(entry.type()),
                new MonetaryAmount(entry.amount(), entry.currency()),
                convertedAmount,
                entry.accountName(),
                entry.instrumentId(),
                entry.quantity(),
                entry.instrumentSymbol(),
                entry.envelopeId()
        );
    }

    @Override
    public List<TransactionExportRow> listEntriesForExport(String ledgerId, Collection<String> accountIds,
                                                           LocalDate from, LocalDate toExclusive) {
        // Predicates are spliced in (and their params bound) only when present:
        // JdbcClient rejects bound params that do not appear in the SQL.
        final var accountFilter = accountIds != null && !accountIds.isEmpty()
                ? " AND te.account_id IN (:accountIds)" : "";
        final var fromFilter = from != null ? " AND t.date >= :from" : "";
        final var toFilter = toExclusive != null ? " AND t.date < :toExclusive" : "";

        final var sql = sqlFiles.splice(sqlFiles.load("transactions/list-entries-for-export.sql"), OPTIONAL_FILTERS,
                accountFilter + fromFilter + toFilter);
        final var spec = jdbcClient.sql(sql)
                .param("ledgerId", ledgerId);
        if (!accountFilter.isEmpty()) {
            spec.param("accountIds", List.copyOf(accountIds));
        }
        if (from != null) {
            spec.param("from", Date.valueOf(from));
        }
        if (toExclusive != null) {
            spec.param("toExclusive", Date.valueOf(toExclusive));
        }

        return spec.query(DBTransactionWithEntry.class)
                .list()
                .stream()
                // The LEFT JOIN yields one null-entry row for entry-less transactions.
                .filter(row -> row.entryId() != null)
                .map(this::toExportRow)
                .toList();
    }

    private TransactionExportRow toExportRow(DBTransactionWithEntry row) {
        return new TransactionExportRow(
                row.transactionId(),
                row.date(),
                row.createdAt(),
                row.description(),
                row.entryId(),
                row.accountId(),
                row.accountName(),
                TransactionEntryType.valueOf(row.type()),
                row.amount(),
                row.currency(),
                row.toAmount(),
                row.toCurrency(),
                row.instrumentId(),
                row.quantity(),
                row.instrumentSymbol(),
                row.envelopeId());
    }

    record DBAccountBalanceRow(String accountId, BigDecimal balance) {}

    @Override
    public Map<String, BigDecimal> getAccountBalancesAsOf(String ledgerId, Collection<String> accountIds,
                                                          LocalDate toExclusive) {
        if (accountIds == null || accountIds.isEmpty()) {
            return Map.of();
        }

        final var dateFilter = toExclusive != null ? " AND t.date < :toExclusive" : "";
        final var sql = sqlFiles.splice(sqlFiles.load("transactions/get-account-balances-as-of.sql"), OPTIONAL_FILTERS,
                dateFilter);
        final var spec = jdbcClient.sql(sql)
                .param("ledgerId", ledgerId)
                .param("accountIds", List.copyOf(accountIds));
        if (toExclusive != null) {
            spec.param("toExclusive", Date.valueOf(toExclusive));
        }

        return spec.query(DBAccountBalanceRow.class)
                .list()
                .stream()
                .collect(toMap(DBAccountBalanceRow::accountId, DBAccountBalanceRow::balance));
    }

    @Override
    public List<String> findDistinctDescriptions(String ledgerId) {
        return jdbcClient.sql(sqlFiles.load("transactions/find-distinct-descriptions.sql"))
                .param("ledgerId", ledgerId)
                .query(String.class)
                .list();
    }

    @Override
    public List<Transaction> findTransactionTemplates(String ledgerId) {
        // Get the most recent transaction for each unique description
        final var results = jdbcClient.sql(sqlFiles.load("transactions/find-transaction-templates.sql"))
                .param("ledgerId", ledgerId)
                .query(DBTransactionWithEntry.class)
                .list();

        return groupToTransactions(results);
    }

    record DBMonthlyReportRow(String currency, String category, BigDecimal total) {}

    @Override
    public MonthlyReport getMonthlyReport(String ledgerId, int year, int month) {
        final var rows = jdbcClient.sql(sqlFiles.load("transactions/get-monthly-report.sql"))
                .param("ledgerId", ledgerId)
                .param("periodStart", dateRanges.monthStart(year, month))
                .param("periodEnd", dateRanges.monthEnd(year, month))
                .query(DBMonthlyReportRow.class)
                .list();

        Map<String, BigDecimal> incomeByCurrency = new HashMap<>();
        Map<String, BigDecimal> expensesByCurrency = new HashMap<>();

        for (var row : rows) {
            if ("INCOME".equals(row.category())) {
                incomeByCurrency.put(row.currency(), row.total());
            } else if ("EXPENSE".equals(row.category())) {
                expensesByCurrency.put(row.currency(), row.total());
            }
        }

        return new MonthlyReport(year, month, incomeByCurrency, expensesByCurrency);
    }

    record DBExpenseBreakdownRow(String accountId, BigDecimal amount) {}

    @Override
    public MonthlyExpenseBreakdown getMonthlyExpenseBreakdown(String ledgerId, int year, int month) {
        final var rows = jdbcClient.sql(sqlFiles.load("transactions/get-monthly-expense-breakdown.sql"))
                .param("ledgerId", ledgerId)
                .param("year", year)
                .param("month", month)
                .query(DBExpenseBreakdownRow.class)
                .list();

        Map<String, BigDecimal> expensesByAccountId = new HashMap<>();
        for (var row : rows) {
            if (row.amount() != null && row.amount().compareTo(BigDecimal.ZERO) != 0) {
                expensesByAccountId.put(row.accountId(), row.amount());
            }
        }

        return new MonthlyExpenseBreakdown(year, month, expensesByAccountId);
    }

    record DBIncomeBreakdownRow(String accountId, BigDecimal amount) {}

    @Override
    public MonthlyIncomeBreakdown getMonthlyIncomeBreakdown(String ledgerId, int year, int month) {
        final var rows = jdbcClient.sql(sqlFiles.load("transactions/get-monthly-income-breakdown.sql"))
                .param("ledgerId", ledgerId)
                .param("year", year)
                .param("month", month)
                .query(DBIncomeBreakdownRow.class)
                .list();

        Map<String, BigDecimal> incomeByAccountId = new HashMap<>();
        for (var row : rows) {
            if (row.amount() != null && row.amount().compareTo(BigDecimal.ZERO) != 0) {
                incomeByAccountId.put(row.accountId(), row.amount());
            }
        }

        return new MonthlyIncomeBreakdown(year, month, incomeByAccountId);
    }
}
