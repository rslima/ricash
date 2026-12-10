package com.rslima.ricash.ledgers.transactions;

import com.rslima.ricash.ledgers.LedgerRef;
import com.rslima.ricash.ledgers.LedgerAccess;
import com.rslima.ricash.ledgers.MonetaryAmount;
import com.rslima.ricash.ledgers.accounts.AccountRef;
import com.rslima.ricash.ledgers.accounts.AccountRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeRepository;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateService;
import com.rslima.ricash.ledgers.instruments.InstrumentRepository;

import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.time.LocalDate;
import java.util.function.Function;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Slf4j
public class TransactionServiceBean implements TransactionService {

    /**
     * Where a user gets a rate the conversion could not find: none stored, and
     * the provider not asked (an unknown currency code, the daily lookup limit)
     * or without one.
     */
    private static final String NO_RATE_HINT = " (add one on the Exchange Rates page)";

    private final TransactionRepository transactionRepository;
    private final LedgerAccess ledgerAccess;
    private final AccountRepository accountRepository;
    private final ExchangeRateService exchangeRateService;
    private final EnvelopeRepository envelopeRepository;
    private final InstrumentRepository instrumentRepository;
    private final Clock clock;

    @Override
    public Page<Transaction> listLedgerTransactions(String userId, String ledgerSlug, Pageable pageRequest) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.listLedgerTransactions(ledger.id(), pageRequest);
    }

    @Override
    public Page<Transaction> searchByDescription(String userId, String ledgerSlug, String description, Pageable pageRequest) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.searchByDescription(ledger.id(), description, pageRequest);
    }

    @Override
    public Page<Transaction> listAccountTransactions(String userId, String ledgerSlug, String accountId, Pageable pageRequest) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.listAccountTransactions(ledger.id(), accountId, pageRequest);
    }

    @Override
    public Page<Transaction> listCategoryTransactions(String userId, String ledgerSlug, String accountId, int year, int month, Pageable pageRequest) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.listCategoryTransactions(ledger.id(), accountId, year, month, pageRequest);
    }

    @Override
    public Page<CategoryTransaction> listCategoryTransactionAmounts(String userId, String ledgerSlug, String accountId, int year, int month, Pageable pageRequest) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.listCategoryTransactionAmounts(ledger.id(), accountId, year, month, pageRequest);
    }

    @Override
    public Optional<Transaction> find(String userId, String ledgerSlug, String transactionId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.findById(ledger.id(), transactionId);
    }

    @Override
    @Transactional
    public Transaction create(String userId, String ledgerSlug, CreateTransactionRequest request) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        final var transaction = buildTransaction(userId, ledger, UuidCreator.getTimeOrderedEpoch().toString(),
                Instant.now(clock), request.date(), request.description(), request.entries());
        transactionRepository.create(ledger.id(), transaction);
        log.info("Created transaction {} in ledger {} ({} entries)", transaction.id(), ledger.slug(), entryCount(transaction));

        // Fetch the created transaction to get account names populated
        return transactionRepository.findById(ledger.id(), transaction.id())
                .orElseThrow(() -> new TransactionNotFoundException(transaction.id()));
    }

    @Override
    @Transactional
    public Transaction update(String userId, String ledgerSlug, String transactionId, UpdateTransactionRequest request) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        // Verify transaction exists
        final var existing = transactionRepository.findById(ledger.id(), transactionId)
                .orElseThrow(() -> new TransactionNotFoundException(transactionId));

        final var transaction = buildTransaction(userId, ledger, transactionId, existing.createdAt(),
                request.date(), request.description(), request.entries());
        transactionRepository.update(ledger.id(), transaction);
        log.info("Updated transaction {} in ledger {} ({} entries)", transactionId, ledger.slug(), entryCount(transaction));

        // Fetch the updated transaction to get account names populated
        return transactionRepository.findById(ledger.id(), transactionId)
                .orElseThrow(() -> new TransactionNotFoundException(transactionId));
    }

    @Override
    @Transactional
    public void delete(String userId, String ledgerSlug, String transactionId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        // Ledger-scoped existence check first: an id from another ledger must
        // be a 404, never a delete.
        transactionRepository.findById(ledger.id(), transactionId)
                .orElseThrow(() -> new TransactionNotFoundException(transactionId));

        transactionRepository.delete(ledger.id(), transactionId);
        log.info("Deleted transaction {} in ledger {}", transactionId, ledger.slug());
    }

    private static int entryCount(Transaction transaction) {
        return transaction.debitEntries().size() + transaction.creditEntries().size();
    }

    /**
     * Shared by create and update: resolves and converts the entries,
     * enforces the per-currency balance, and splits debits from credits.
     * {@code userId} owns the ledger; conversions use their exchange rates.
     */
    private Transaction buildTransaction(String userId, LedgerRef ledger, String id, Instant createdAt, LocalDate date,
                                         String description, List<TransactionEntryRequest> requestEntries) {
        List<TransactionEntry> entries = processEntries(userId, ledger, requestEntries, date);
        validateMultiCurrencyBalance(entries);

        List<TransactionEntry> debitEntries = entries.stream()
                .filter(e -> e.type() == TransactionEntryType.DEBIT)
                .toList();
        List<TransactionEntry> creditEntries = entries.stream()
                .filter(e -> e.type() == TransactionEntryType.CREDIT)
                .toList();

        return new Transaction(id, date, createdAt, description, creditEntries, debitEntries);
    }

    private List<TransactionEntry> processEntries(String userId, LedgerRef ledger, List<TransactionEntryRequest> requestEntries,
                                                  LocalDate transactionDate) {
        // One batched lookup instead of one (expensive, balance-computing)
        // findById per entry - entries only need the account's currency and name.
        Set<String> accountIds = requestEntries.stream()
                .map(TransactionEntryRequest::accountId)
                .collect(Collectors.toSet());
        Map<String, AccountRef> accountsById = accountRepository.findRefsByIds(ledger.id(), accountIds).stream()
                .collect(Collectors.toMap(AccountRef::id, account -> account));

        final Map<String, String> envelopeCurrencies = new HashMap<>();
        requireOwnedIds("Envelope", requestEntries, TransactionEntryRequest::envelopeId, ids -> {
            envelopeCurrencies.putAll(envelopeRepository.findCurrenciesByIds(ledger.id(), ids));
            return envelopeCurrencies.keySet();
        });
        requireOwnedIds("Instrument", requestEntries, TransactionEntryRequest::instrumentId,
                ids -> instrumentRepository.findIdsIn(ledger.id(), ids));

        List<TransactionEntry> entries = new ArrayList<>();

        for (var requestEntry : requestEntries) {
            AccountRef account = accountsById.get(requestEntry.accountId());
            if (account == null) {
                throw new IllegalArgumentException("Account not found: " + requestEntry.accountId());
            }

            MonetaryAmount originalAmount = new MonetaryAmount(requestEntry.amount(), requestEntry.currency());
            MonetaryAmount convertedAmount = null;

            // Check if currency conversion is needed
            if (!requestEntry.currency().equals(account.currency())) {
                // If toAmount and toCurrency are provided, use them
                if (requestEntry.toAmount() != null && requestEntry.toCurrency() != null) {
                    if (!requestEntry.toCurrency().equals(account.currency())) {
                        throw new IllegalArgumentException(
                                "Converted currency (" + requestEntry.toCurrency() +
                                        ") must match account currency (" + account.currency() + ") for account " + account.name()
                        );
                    }
                    convertedAmount = new MonetaryAmount(requestEntry.toAmount(), requestEntry.toCurrency());
                    log.debug("Using the provided {} -> {} conversion", requestEntry.currency(), requestEntry.toCurrency());
                } else {
                    // Auto-convert using exchange rate service
                    convertedAmount = exchangeRateService.convert(userId, originalAmount, account.currency(), transactionDate)
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Cannot convert " + requestEntry.currency() + " to " + account.currency() +
                                            " for account " + account.name() + " - no exchange rate available for date " + transactionDate
                                            + NO_RATE_HINT
                            ));
                    log.debug("Auto-converted {} -> {}", originalAmount.currency(), convertedAmount.currency());
                }
            }

            entries.add(new TransactionEntry(
                    requestEntry.accountId(),
                    requestEntry.type(),
                    originalAmount,
                    convertedAmount,
                    account.name(),
                    requestEntry.instrumentId(),
                    requestEntry.quantity(),
                    null,  // instrumentSymbol will be populated by the repository on fetch
                    requestEntry.envelopeId(),
                    envelopeAmount(userId, originalAmount, convertedAmount,
                            envelopeCurrencies.get(requestEntry.envelopeId()), transactionDate)
            ));
        }

        return entries;
    }

    /**
     * What an entry counts toward its envelope, in the envelope's currency,
     * when neither of its own amounts is in that currency: its original amount
     * converted at the transaction date, like the account conversion. Null
     * otherwise; the summary trigger then takes the amount that is in the
     * envelope's currency (V18). Debits and credits alike (V19).
     */
    private BigDecimal envelopeAmount(String userId, MonetaryAmount originalAmount,
                                      MonetaryAmount convertedAmount, String envelopeCurrency,
                                      LocalDate transactionDate) {
        if (envelopeCurrency == null
                || originalAmount.currency().equals(envelopeCurrency)
                || (convertedAmount != null && convertedAmount.currency().equals(envelopeCurrency))) {
            return null;
        }
        return exchangeRateService.convert(userId, originalAmount, envelopeCurrency, transactionDate)
                .map(MonetaryAmount::amount)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Cannot convert " + originalAmount.currency() + " to the envelope's currency "
                                + envelopeCurrency + " - no exchange rate available for date " + transactionDate
                                + NO_RATE_HINT));
    }

    /**
     * Rejects entry references (envelope, instrument) that are not in this
     * ledger. The foreign keys only prove such a row exists somewhere; a
     * foreign envelope id would otherwise book spending into another user's
     * budget through the V13 trigger.
     */
    private static void requireOwnedIds(String kind, List<TransactionEntryRequest> requestEntries,
                                        Function<TransactionEntryRequest, String> idOf,
                                        Function<Set<String>, Set<String>> findOwnedIds) {
        Set<String> ids = requestEntries.stream()
                .map(idOf)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.isEmpty()) {
            return;
        }

        Set<String> owned = findOwnedIds.apply(ids);
        for (String id : ids) {
            if (!owned.contains(id)) {
                throw new IllegalArgumentException(kind + " not found: " + id);
            }
        }
    }

    /**
     * Validates that transaction entries balance for each currency.
     * Groups entries by the ORIGINAL currency (entry.amount().currency()) and ensures
     * debits equal credits for each currency group.
     *
     * This allows multi-currency transactions where, for example:
     * - Debit 1067.93 BRL from USD account (converted to 191.88 USD)
     * - Credit 1067.93 BRL to BRL account
     * Both entries are in BRL (the transaction currency), so they balance.
     */
    private void validateMultiCurrencyBalance(List<TransactionEntry> entries) {
        // Group by ORIGINAL currency (the transaction currency, not the account currency)
        Map<String, List<TransactionEntry>> byCurrency = entries.stream()
                .collect(Collectors.groupingBy(entry -> entry.amount().currency()));

        for (Map.Entry<String, List<TransactionEntry>> currencyGroup : byCurrency.entrySet()) {
            String currency = currencyGroup.getKey();
            List<TransactionEntry> currencyEntries = currencyGroup.getValue();

            BigDecimal debits = BigDecimal.ZERO;
            BigDecimal credits = BigDecimal.ZERO;

            for (TransactionEntry entry : currencyEntries) {
                // Use the ORIGINAL amount (transaction currency), not the converted amount
                BigDecimal amount = entry.amount().amount();

                if (entry.type() == TransactionEntryType.DEBIT) {
                    debits = debits.add(amount);
                } else {
                    credits = credits.add(amount);
                }
            }

            if (debits.compareTo(credits) != 0) {
                throw new IllegalArgumentException(
                        "Transaction is not balanced for currency " + currency +
                                ": debits (" + debits + ") must equal credits (" + credits + ")"
                );
            }

            log.debug("Currency {} is balanced", currency);
        }
    }

    @Override
    public List<String> getDistinctDescriptions(String userId, String ledgerSlug) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.findDistinctDescriptions(ledger.id());
    }

    @Override
    public List<Transaction> getTransactionTemplates(String userId, String ledgerSlug) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.findTransactionTemplates(ledger.id());
    }

    @Override
    public MonthlyReport getMonthlyReport(String userId, String ledgerSlug, int year, int month) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.getMonthlyReport(ledger.id(), year, month);
    }

    @Override
    public MonthlyExpenseBreakdown getMonthlyExpenseBreakdown(String userId, String ledgerSlug, int year, int month) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.getMonthlyExpenseBreakdown(ledger.id(), year, month);
    }

    @Override
    public MonthlyIncomeBreakdown getMonthlyIncomeBreakdown(String userId, String ledgerSlug, int year, int month) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return transactionRepository.getMonthlyIncomeBreakdown(ledger.id(), year, month);
    }

}
