package com.rslima.ricash.ledgers.transactions;

import com.rslima.ricash.ledgers.LedgerRef;
import com.rslima.ricash.ledgers.LedgerAccess;
import com.rslima.ricash.ledgers.LedgerNotFoundException;
import com.rslima.ricash.ledgers.LedgerRepository;
import com.rslima.ricash.ledgers.MonetaryAmount;
import com.rslima.ricash.ledgers.accounts.Account;
import com.rslima.ricash.ledgers.accounts.AccountRef;
import com.rslima.ricash.ledgers.accounts.AccountStatus;
import com.rslima.ricash.ledgers.accounts.AccountType;
import com.rslima.ricash.ledgers.accounts.AccountRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeRepository;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateService;
import com.rslima.ricash.ledgers.instruments.InstrumentRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.ZoneOffset;
import java.time.Clock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceBeanTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-01-15T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private LedgerRepository ledgerRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private ExchangeRateService exchangeRateService;

    @Mock
    private EnvelopeRepository envelopeRepository;

    @Mock
    private InstrumentRepository instrumentRepository;

    private TransactionServiceBean transactionService;

    private static final String USER_ID = "test-user";
    private static final String LEDGER_ID = "ledger-id";
    private static final String LEDGER_SLUG = "test-ledger";
    private static final String TRANSACTION_ID = "txn-id";
    private static final LocalDate DATE = LocalDate.of(2026, 1, 15);

    @BeforeEach
    void setUp() {
        transactionService = new TransactionServiceBean(transactionRepository, new LedgerAccess(ledgerRepository), accountRepository,
                exchangeRateService, envelopeRepository, instrumentRepository, CLOCK);
    }

    @Test
    void listLedgerTransactions_delegatesToRepository() {
        var pageRequest = PageRequest.of(0, 20);
        var transaction = createTestTransaction();
        var page = new PageImpl<>(List.of(transaction), pageRequest, 1);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.listLedgerTransactions(LEDGER_ID, pageRequest)).thenReturn(page);

        var result = transactionService.listLedgerTransactions(USER_ID, LEDGER_SLUG, pageRequest);

        assertThat(result.getContent()).hasSize(1);
        verify(transactionRepository).listLedgerTransactions(LEDGER_ID, pageRequest);
    }

    @Test
    void listAccountTransactions_delegatesToRepository() {
        var pageRequest = PageRequest.of(0, 20);
        var accountId = "account-1";
        var transaction = createTestTransaction();
        var page = new PageImpl<>(List.of(transaction), pageRequest, 1);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.listAccountTransactions(LEDGER_ID, accountId, pageRequest)).thenReturn(page);

        var result = transactionService.listAccountTransactions(USER_ID, LEDGER_SLUG, accountId, pageRequest);

        assertThat(result.getContent()).hasSize(1);
        verify(transactionRepository).listAccountTransactions(LEDGER_ID, accountId, pageRequest);
    }

    @Test
    void find_delegatesToRepository() {
        var transaction = createTestTransaction();

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.findById(LEDGER_ID, TRANSACTION_ID)).thenReturn(Optional.of(transaction));

        var result = transactionService.find(USER_ID, LEDGER_SLUG, TRANSACTION_ID);

        assertThat(result).isPresent();
        assertThat(result.get().id()).isEqualTo(TRANSACTION_ID);
    }

    @Test
    void delete_delegatesToRepository() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.findById(LEDGER_ID, TRANSACTION_ID)).thenReturn(Optional.of(createTestTransaction()));

        transactionService.delete(USER_ID, LEDGER_SLUG, TRANSACTION_ID);

        verify(transactionRepository).delete(LEDGER_ID, TRANSACTION_ID);
    }

    @Test
    void delete_transactionNotInLedger_throwsWithoutDeleting() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.findById(LEDGER_ID, TRANSACTION_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.delete(USER_ID, LEDGER_SLUG, TRANSACTION_ID))
                .isInstanceOf(TransactionNotFoundException.class);
        verify(transactionRepository, never()).delete(any(), any());
    }

    @Test
    void getDistinctDescriptions_delegatesToRepository() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.findDistinctDescriptions(LEDGER_ID)).thenReturn(List.of("Groceries", "Rent"));

        var result = transactionService.getDistinctDescriptions(USER_ID, LEDGER_SLUG);

        assertThat(result).containsExactly("Groceries", "Rent");
    }

    @Test
    void getTransactionTemplates_delegatesToRepository() {
        var template = createTestTransaction();
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.findTransactionTemplates(LEDGER_ID)).thenReturn(List.of(template));

        var result = transactionService.getTransactionTemplates(USER_ID, LEDGER_SLUG);

        assertThat(result).hasSize(1);
    }

    @Test
    void create_singleCurrencyBalancedTransaction() {
        var account = createTestAccount("acc-1", "Checking", "USD");
        var request = new CreateTransactionRequest(DATE, "Groceries", List.of(
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(account)));
        when(transactionRepository.findById(eq(LEDGER_ID), any())).thenReturn(Optional.of(createTestTransaction()));

        var result = transactionService.create(USER_ID, LEDGER_SLUG, request);

        assertThat(result).isNotNull();
        verify(transactionRepository).create(eq(LEDGER_ID), any(Transaction.class));
        // Entries must not trigger one balance-computing findById per entry.
        verify(accountRepository).findRefsByIds(eq(LEDGER_ID), any());
        verify(accountRepository, never()).findById(any(), any());
    }

    @Test
    void create_unknownAccount_throws() {
        var request = new CreateTransactionRequest(DATE, "Groceries", List.of(
                new TransactionEntryRequest("ghost", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("ghost", BigDecimal.TEN, "USD", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of());

        assertThatThrownBy(() -> transactionService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Account not found");
    }

    @Test
    void create_multiCurrencyWithExplicitConversion() {
        var usdAccount = createTestAccount("acc-usd", "USD Account", "USD");
        var brlAccount = createTestAccount("acc-brl", "BRL Account", "BRL");

        var request = new CreateTransactionRequest(DATE, "Transfer", List.of(
                new TransactionEntryRequest("acc-usd", new BigDecimal("1000"), "BRL", new BigDecimal("180"), "USD", TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("acc-brl", new BigDecimal("1000"), "BRL", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(usdAccount), ref(brlAccount)));
        when(transactionRepository.findById(eq(LEDGER_ID), any())).thenReturn(Optional.of(createTestTransaction()));

        var result = transactionService.create(USER_ID, LEDGER_SLUG, request);

        assertThat(result).isNotNull();
        verify(transactionRepository).create(eq(LEDGER_ID), any(Transaction.class));
    }

    @Test
    void create_multiCurrencyWithAutoConversion() {
        var usdAccount = createTestAccount("acc-usd", "USD Account", "USD");
        var brlAccount = createTestAccount("acc-brl", "BRL Account", "BRL");

        var request = new CreateTransactionRequest(DATE, "Transfer", List.of(
                new TransactionEntryRequest("acc-usd", new BigDecimal("1000"), "BRL", null, null, TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("acc-brl", new BigDecimal("1000"), "BRL", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(usdAccount), ref(brlAccount)));
        when(exchangeRateService.convert(eq(USER_ID), any(MonetaryAmount.class), eq("USD"), eq(DATE)))
                .thenReturn(Optional.of(new MonetaryAmount(new BigDecimal("180.00"), "USD")));
        when(transactionRepository.findById(eq(LEDGER_ID), any())).thenReturn(Optional.of(createTestTransaction()));

        var result = transactionService.create(USER_ID, LEDGER_SLUG, request);

        assertThat(result).isNotNull();
        verify(exchangeRateService).convert(eq(USER_ID), any(MonetaryAmount.class), eq("USD"), eq(DATE));
    }

    @Test
    void create_autoConversionNoRateAvailable_throws() {
        var usdAccount = createTestAccount("acc-usd", "USD Account", "USD");
        var brlAccount = createTestAccount("acc-brl", "BRL Account", "BRL");

        var request = new CreateTransactionRequest(DATE, "Transfer", List.of(
                new TransactionEntryRequest("acc-usd", new BigDecimal("1000"), "BRL", null, null, TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("acc-brl", new BigDecimal("1000"), "BRL", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(usdAccount), ref(brlAccount)));
        when(exchangeRateService.convert(eq(USER_ID), any(MonetaryAmount.class), eq("USD"), eq(DATE)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no exchange rate available");
    }

    @Test
    void create_toCurrencyMismatch_throws() {
        var usdAccount = createTestAccount("acc-usd", "USD Account", "USD");

        var request = new CreateTransactionRequest(DATE, "Transfer", List.of(
                new TransactionEntryRequest("acc-usd", new BigDecimal("1000"), "BRL", new BigDecimal("180"), "EUR", TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("acc-usd", new BigDecimal("1000"), "BRL", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(usdAccount)));

        assertThatThrownBy(() -> transactionService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must match account currency");
    }

    @Test
    void create_envelopeOutsideLedger_throwsWithoutWriting() {
        var account = createTestAccount("acc-1", "Checking", "USD");
        var request = new CreateTransactionRequest(DATE, "Groceries", List.of(
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, null, null, "foreign-env"),
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(account)));
        when(envelopeRepository.findCurrenciesByIds(LEDGER_ID, Set.of("foreign-env"))).thenReturn(Map.of());

        assertThatThrownBy(() -> transactionService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Envelope not found: foreign-env");
        verify(transactionRepository, never()).create(any(), any());
    }

    @Test
    void create_instrumentOutsideLedger_throwsWithoutWriting() {
        var account = createTestAccount("acc-1", "Brokerage", "USD");
        var request = new CreateTransactionRequest(DATE, "Buy", List.of(
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, "foreign-instr", BigDecimal.ONE, null),
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(account)));
        when(instrumentRepository.findIdsIn(LEDGER_ID, Set.of("foreign-instr"))).thenReturn(Set.of());

        assertThatThrownBy(() -> transactionService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Instrument not found: foreign-instr");
        verify(transactionRepository, never()).create(any(), any());
    }

    @Test
    void create_ownEnvelopeAndInstrument_isAccepted() {
        var account = createTestAccount("acc-1", "Brokerage", "USD");
        var request = new CreateTransactionRequest(DATE, "Buy", List.of(
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, "instr-1", BigDecimal.ONE, "env-1"),
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(account)));
        when(envelopeRepository.findCurrenciesByIds(LEDGER_ID, Set.of("env-1"))).thenReturn(Map.of("env-1", "USD"));
        when(instrumentRepository.findIdsIn(LEDGER_ID, Set.of("instr-1"))).thenReturn(Set.of("instr-1"));
        when(transactionRepository.findById(eq(LEDGER_ID), any())).thenReturn(Optional.of(createTestTransaction()));

        transactionService.create(USER_ID, LEDGER_SLUG, request);

        verify(transactionRepository).create(eq(LEDGER_ID), any(Transaction.class));
    }

    @Test
    void create_spendingInTheEnvelopeCurrency_needsNoEnvelopeAmount() {
        // A BRL charge to a USD card, into a BRL envelope: the original amount is in the envelope's currency.
        var card = createTestAccount("card", "Card", "USD");
        var request = new CreateTransactionRequest(DATE, "Groceries", List.of(
                new TransactionEntryRequest("card", new BigDecimal("100"), "BRL", new BigDecimal("20"), "USD",
                        TransactionEntryType.DEBIT, null, null, "env-brl"),
                new TransactionEntryRequest("card", new BigDecimal("100"), "BRL", new BigDecimal("20"), "USD",
                        TransactionEntryType.CREDIT, null, null, null)
        ));

        var debit = createdDebit(request, card, Map.of("env-brl", "BRL"));

        assertThat(debit.envelopeAmount()).isNull();
        verifyNoInteractions(exchangeRateService);
    }

    @Test
    void create_convertedAmountInTheEnvelopeCurrency_needsNoEnvelopeAmount() {
        // A EUR purchase on a BRL account, into a BRL envelope: the converted amount is in its currency.
        var checking = createTestAccount("checking", "Checking", "BRL");
        var request = new CreateTransactionRequest(DATE, "Groceries", List.of(
                new TransactionEntryRequest("checking", new BigDecimal("10"), "EUR", new BigDecimal("60"), "BRL",
                        TransactionEntryType.DEBIT, null, null, "env-brl"),
                new TransactionEntryRequest("checking", new BigDecimal("10"), "EUR", new BigDecimal("60"), "BRL",
                        TransactionEntryType.CREDIT, null, null, null)
        ));

        var debit = createdDebit(request, checking, Map.of("env-brl", "BRL"));

        assertThat(debit.envelopeAmount()).isNull();
        verifyNoInteractions(exchangeRateService);
    }

    @Test
    void create_spendingInAnotherCurrency_storesItConvertedToTheEnvelopeCurrency() {
        var card = createTestAccount("card", "Card", "USD");
        var request = new CreateTransactionRequest(DATE, "Groceries", List.of(
                new TransactionEntryRequest("card", new BigDecimal("20"), "USD", null, null,
                        TransactionEntryType.DEBIT, null, null, "env-brl"),
                new TransactionEntryRequest("card", new BigDecimal("20"), "USD", null, null,
                        TransactionEntryType.CREDIT, null, null, null)
        ));
        when(exchangeRateService.convert(USER_ID, new MonetaryAmount(new BigDecimal("20"), "USD"), "BRL", DATE))
                .thenReturn(Optional.of(new MonetaryAmount(new BigDecimal("100.00"), "BRL")));

        var debit = createdDebit(request, card, Map.of("env-brl", "BRL"));

        assertThat(debit.envelopeAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    void create_spendingWithNoRateIntoTheEnvelopeCurrency_throwsWithoutWriting() {
        var card = createTestAccount("card", "Card", "USD");
        var request = new CreateTransactionRequest(DATE, "Groceries", List.of(
                new TransactionEntryRequest("card", new BigDecimal("20"), "USD", null, null,
                        TransactionEntryType.DEBIT, null, null, "env-brl"),
                new TransactionEntryRequest("card", new BigDecimal("20"), "USD", null, null,
                        TransactionEntryType.CREDIT, null, null, null)
        ));
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(card)));
        when(envelopeRepository.findCurrenciesByIds(LEDGER_ID, Set.of("env-brl"))).thenReturn(Map.of("env-brl", "BRL"));
        when(exchangeRateService.convert(eq(USER_ID), any(), eq("BRL"), eq(DATE))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Cannot convert USD to the envelope's currency BRL - no exchange rate available for date 2026-01-15 (add one on the Exchange Rates page)");
        verify(transactionRepository, never()).create(any(), any());
    }

    @Test
    void create_creditTaggedWithAnEnvelope_isConvertedToo() {
        // A refund counts toward its envelope as well (V19), so it needs the envelope amount.
        var card = createTestAccount("card", "Card", "USD");
        var request = new CreateTransactionRequest(DATE, "Refund", List.of(
                new TransactionEntryRequest("card", new BigDecimal("20"), "USD", null, null,
                        TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("card", new BigDecimal("20"), "USD", null, null,
                        TransactionEntryType.CREDIT, null, null, "env-brl")
        ));
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(card)));
        when(envelopeRepository.findCurrenciesByIds(LEDGER_ID, Set.of("env-brl"))).thenReturn(Map.of("env-brl", "BRL"));
        when(exchangeRateService.convert(USER_ID, new MonetaryAmount(new BigDecimal("20"), "USD"), "BRL", DATE))
                .thenReturn(Optional.of(new MonetaryAmount(new BigDecimal("100.00"), "BRL")));
        when(transactionRepository.findById(eq(LEDGER_ID), any())).thenReturn(Optional.of(createTestTransaction()));
        var created = ArgumentCaptor.forClass(Transaction.class);

        transactionService.create(USER_ID, LEDGER_SLUG, request);

        verify(transactionRepository).create(eq(LEDGER_ID), created.capture());
        assertThat(created.getValue().creditEntries().getFirst().envelopeAmount()).isEqualByComparingTo("100.00");
        assertThat(created.getValue().debitEntries().getFirst().envelopeAmount()).isNull();
    }

    /** Creates the transaction and returns the debit entry handed to the repository. */
    private TransactionEntry createdDebit(CreateTransactionRequest request, Account account,
                                          Map<String, String> envelopeCurrencies) {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(account)));
        when(envelopeRepository.findCurrenciesByIds(LEDGER_ID, envelopeCurrencies.keySet())).thenReturn(envelopeCurrencies);
        when(transactionRepository.findById(eq(LEDGER_ID), any())).thenReturn(Optional.of(createTestTransaction()));
        var created = ArgumentCaptor.forClass(Transaction.class);

        transactionService.create(USER_ID, LEDGER_SLUG, request);

        verify(transactionRepository).create(eq(LEDGER_ID), created.capture());
        return created.getValue().debitEntries().getFirst();
    }

    @Test
    void create_unbalancedEntries_throws() {
        var account = createTestAccount("acc-1", "Checking", "USD");

        var request = new CreateTransactionRequest(DATE, "Bad", List.of(
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("acc-1", BigDecimal.ONE, "USD", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(account)));

        assertThatThrownBy(() -> transactionService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not balanced");
    }

    @Test
    void update_existingTransaction() {
        var account = createTestAccount("acc-1", "Checking", "USD");
        var existing = createTestTransaction();
        var request = new UpdateTransactionRequest(DATE, "Updated", List.of(
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, null, null, null),
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.CREDIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.findById(LEDGER_ID, TRANSACTION_ID)).thenReturn(Optional.of(existing));
        when(accountRepository.findRefsByIds(eq(LEDGER_ID), any())).thenReturn(List.of(ref(account)));

        var result = transactionService.update(USER_ID, LEDGER_SLUG, TRANSACTION_ID, request);

        assertThat(result).isNotNull();
        verify(transactionRepository).update(eq(LEDGER_ID), any(Transaction.class));
    }

    @Test
    void update_notFound_throws() {
        var request = new UpdateTransactionRequest(DATE, "Updated", List.of(
                new TransactionEntryRequest("acc-1", BigDecimal.TEN, "USD", null, null, TransactionEntryType.DEBIT, null, null, null)
        ));

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(transactionRepository.findById(LEDGER_ID, TRANSACTION_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.update(USER_ID, LEDGER_SLUG, TRANSACTION_ID, request))
                .isInstanceOf(TransactionNotFoundException.class);
    }

    @Test
    void ledgerNotFound_throws() {
        var pageRequest = PageRequest.of(0, 20);
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.listLedgerTransactions(USER_ID, LEDGER_SLUG, pageRequest))
                .isInstanceOf(LedgerNotFoundException.class);
    }

    private LedgerRef createTestLedger() {
        return new LedgerRef(LEDGER_ID, LEDGER_SLUG, "USD");
    }

    private Transaction createTestTransaction() {
        var debit = new TransactionEntry("acc-1", TransactionEntryType.DEBIT, new MonetaryAmount(BigDecimal.TEN, "USD"), null, "Checking");
        var credit = new TransactionEntry("acc-2", TransactionEntryType.CREDIT, new MonetaryAmount(BigDecimal.TEN, "USD"), null, "Savings");
        return new Transaction(TRANSACTION_ID, DATE, Instant.now(), "Test Transaction", List.of(credit), List.of(debit));
    }

    private Account createTestAccount(String id, String name, String currency) {
        return new Account(id, name.toLowerCase().replace(" ", "-"), name, null, currency, AccountType.ASSET, AccountStatus.ACTIVE, BigDecimal.ZERO, Instant.now(), null, List.of());
    }

    private AccountRef ref(Account account) {
        return new AccountRef(account.id(), account.name(), account.currency());
    }
}
