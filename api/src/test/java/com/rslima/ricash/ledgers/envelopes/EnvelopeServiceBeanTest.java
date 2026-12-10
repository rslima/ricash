package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.ledgers.LedgerRef;
import com.rslima.ricash.ledgers.LedgerAccess;
import com.rslima.ricash.ledgers.LedgerRepository;
import com.rslima.ricash.ledgers.TreeMerge;
import com.rslima.ricash.ledgers.accounts.AccountNode;
import com.rslima.ricash.ledgers.accounts.AccountRef;
import com.rslima.ricash.ledgers.accounts.AccountRepository;
import com.rslima.ricash.ledgers.accounts.AccountStatus;
import com.rslima.ricash.ledgers.accounts.AccountType;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnvelopeServiceBeanTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-01-15T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private EnvelopeRepository envelopeRepository;

    @Mock
    private EnvelopeAllocationRepository allocationRepository;

    @Mock
    private EnvelopeAccountMappingRepository mappingRepository;

    @Mock
    private LedgerRepository ledgerRepository;

    @Mock
    private AccountRepository accountRepository;

    private EnvelopeServiceBean envelopeService;

    private static final String USER_ID = "test-user";
    private static final String LEDGER_ID = "ledger-id";
    private static final String LEDGER_SLUG = "test-ledger";
    private static final String ENVELOPE_ID = "envelope-id";

    @BeforeEach
    void setUp() {
        envelopeService = new EnvelopeServiceBean(envelopeRepository, allocationRepository, mappingRepository,
                new LedgerAccess(ledgerRepository), accountRepository, new TreeMerge(), CLOCK);
    }

    @Test
    void listLedgerEnvelopes_delegatesToRepository() {
        var pageRequest = PageRequest.of(0, 20);
        var envelope = createTestEnvelope();
        var page = new PageImpl<>(List.of(envelope), pageRequest, 1);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.listLedgerEnvelopes(LEDGER_ID, pageRequest)).thenReturn(page);

        var result = envelopeService.listLedgerEnvelopes(USER_ID, LEDGER_SLUG, pageRequest);

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void find_delegatesToRepository() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));

        var result = envelopeService.find(USER_ID, LEDGER_SLUG, ENVELOPE_ID);

        assertThat(result).isPresent();
        assertThat(result.get().id()).isEqualTo(ENVELOPE_ID);
    }

    @Test
    void create_generatesUUIDAndActiveStatus() {
        var request = new CreateEnvelopeRequest("Groceries", "Food budget", "USD", EnvelopeType.EXPENSE, null);
        var captor = ArgumentCaptor.forClass(Envelope.class);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.create(eq(LEDGER_ID), any(Envelope.class))).thenAnswer(inv -> inv.getArgument(1));

        var result = envelopeService.create(USER_ID, LEDGER_SLUG, request);

        verify(envelopeRepository).create(eq(LEDGER_ID), captor.capture());
        var captured = captor.getValue();
        assertThat(captured.id()).isNotNull().hasSize(36);
        assertThat(captured.name()).isEqualTo("Groceries");
        assertThat(captured.status()).isEqualTo(EnvelopeStatus.ACTIVE);
        assertThat(captured.createdAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    void update_existingEnvelope() {
        var request = new UpdateEnvelopeRequest("Updated", "Desc", EnvelopeType.EXPENSE, "USD", EnvelopeStatus.ACTIVE, null);
        var updated = createTestEnvelope();

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.update(LEDGER_ID, ENVELOPE_ID, "Updated", "Desc", EnvelopeType.EXPENSE, "USD", EnvelopeStatus.ACTIVE, null))
                .thenReturn(updated);

        var result = envelopeService.update(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request);

        assertThat(result).isNotNull();
    }

    @Test
    void update_currencyOfAnEnvelopeWithAllocations_throwsWithoutWriting() {
        var request = new UpdateEnvelopeRequest("Groceries", null, EnvelopeType.EXPENSE, "BRL", EnvelopeStatus.ACTIVE, null);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(allocationRepository.findByEnvelopeId(ENVELOPE_ID)).thenReturn(List.of(
                new EnvelopeAllocation("alloc-1", ENVELOPE_ID, 2026, 3, BigDecimal.TEN, null, Instant.now(), Instant.now())));

        assertThatThrownBy(() -> envelopeService.update(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request))
                .isInstanceOf(EnvelopeCurrencyLockedException.class);
        verify(envelopeRepository, never()).update(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void update_currencyOfAnEnvelopeWithTransactions_throwsWithoutWriting() {
        var request = new UpdateEnvelopeRequest("Groceries", null, EnvelopeType.EXPENSE, "BRL", EnvelopeStatus.ACTIVE, null);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.hasTransactionEntries(ENVELOPE_ID)).thenReturn(true);

        assertThatThrownBy(() -> envelopeService.update(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request))
                .isInstanceOf(EnvelopeCurrencyLockedException.class);
        verify(envelopeRepository, never()).update(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void update_currencyOfAnUnusedEnvelope_isAllowed() {
        var request = new UpdateEnvelopeRequest("Groceries", null, EnvelopeType.EXPENSE, "BRL", EnvelopeStatus.ACTIVE, null);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.hasTransactionEntries(ENVELOPE_ID)).thenReturn(false);
        when(allocationRepository.findByEnvelopeId(ENVELOPE_ID)).thenReturn(List.of());

        envelopeService.update(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request);

        verify(envelopeRepository).update(LEDGER_ID, ENVELOPE_ID, "Groceries", null, EnvelopeType.EXPENSE, "BRL",
                EnvelopeStatus.ACTIVE, null);
    }

    @Test
    void update_notFound_throws() {
        var request = new UpdateEnvelopeRequest("Updated", "Desc", EnvelopeType.EXPENSE, "USD", EnvelopeStatus.ACTIVE, null);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> envelopeService.update(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request))
                .isInstanceOf(EnvelopeNotFoundException.class);
    }

    @Test
    void create_parentOutsideLedger_throwsWithoutWriting() {
        var request = new CreateEnvelopeRequest("Groceries", null, "USD", EnvelopeType.EXPENSE, "foreign-id");

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findIdsIn(LEDGER_ID, List.of("foreign-id"))).thenReturn(Set.of());

        assertThatThrownBy(() -> envelopeService.create(USER_ID, LEDGER_SLUG, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Parent envelope not found: foreign-id");
        verify(envelopeRepository, never()).create(any(), any());
    }

    @Test
    void update_selfAsParent_throwsWithoutWriting() {
        var request = new UpdateEnvelopeRequest("Groceries", null, EnvelopeType.EXPENSE, "USD", EnvelopeStatus.ACTIVE, ENVELOPE_ID);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.findIdsIn(LEDGER_ID, List.of(ENVELOPE_ID))).thenReturn(Set.of(ENVELOPE_ID));
        when(envelopeRepository.findChildEnvelopeIds(LEDGER_ID, ENVELOPE_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> envelopeService.update(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be its own parent");
        verify(envelopeRepository, never()).update(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void update_descendantAsParent_throwsWithoutWriting() {
        var request = new UpdateEnvelopeRequest("Groceries", null, EnvelopeType.EXPENSE, "USD", EnvelopeStatus.ACTIVE, "child-id");

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.findIdsIn(LEDGER_ID, List.of("child-id"))).thenReturn(Set.of("child-id"));
        when(envelopeRepository.findChildEnvelopeIds(LEDGER_ID, ENVELOPE_ID)).thenReturn(List.of("child-id"));
        when(envelopeRepository.findChildEnvelopeIds(LEDGER_ID, "child-id")).thenReturn(List.of());

        assertThatThrownBy(() -> envelopeService.update(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("descendants");
        verify(envelopeRepository, never()).update(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void setEnvelopeAccounts_accountOutsideLedger_throwsWithoutTouchingMappings() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(accountRepository.findRefsByIds(LEDGER_ID, List.of("acc-1", "foreign-acc")))
                .thenReturn(List.of(new AccountRef("acc-1", "Groceries", "USD")));

        assertThatThrownBy(() -> envelopeService.setEnvelopeAccounts(USER_ID, LEDGER_SLUG, ENVELOPE_ID, List.of("acc-1", "foreign-acc")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account not found: foreign-acc");
        verify(mappingRepository, never()).setMappingsForEnvelope(any(), anyList());
    }

    @Test
    void setEnvelopeAccounts_ownAccounts_rewritesMappings() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(accountRepository.findRefsByIds(LEDGER_ID, List.of("acc-1")))
                .thenReturn(List.of(new AccountRef("acc-1", "Groceries", "USD")));

        envelopeService.setEnvelopeAccounts(USER_ID, LEDGER_SLUG, ENVELOPE_ID, List.of("acc-1"));

        verify(mappingRepository).setMappingsForEnvelope(ENVELOPE_ID, List.of("acc-1"));
    }

    @Test
    void delete_leafEnvelope_cleansAllocationsAndMappings() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.findChildEnvelopeIds(LEDGER_ID, ENVELOPE_ID)).thenReturn(List.of());
        when(envelopeRepository.hasTransactionEntries(ENVELOPE_ID)).thenReturn(false);

        envelopeService.delete(USER_ID, LEDGER_SLUG, ENVELOPE_ID);

        verify(allocationRepository).deleteByEnvelopeId(ENVELOPE_ID);
        verify(mappingRepository).deleteByEnvelopeId(ENVELOPE_ID);
        verify(envelopeRepository).delete(LEDGER_ID, ENVELOPE_ID);
    }

    @Test
    void delete_parentWithChildren_deletesRecursively() {
        var childId = "child-envelope";

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.findChildEnvelopeIds(LEDGER_ID, ENVELOPE_ID)).thenReturn(List.of(childId));
        when(envelopeRepository.findChildEnvelopeIds(LEDGER_ID, childId)).thenReturn(List.of());
        when(envelopeRepository.hasTransactionEntries(ENVELOPE_ID)).thenReturn(false);
        when(envelopeRepository.hasTransactionEntries(childId)).thenReturn(false);

        envelopeService.delete(USER_ID, LEDGER_SLUG, ENVELOPE_ID);

        verify(envelopeRepository).delete(LEDGER_ID, childId);
        verify(envelopeRepository).delete(LEDGER_ID, ENVELOPE_ID);
    }

    @Test
    void delete_envelopeWithTransactions_throws() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(envelopeRepository.findChildEnvelopeIds(LEDGER_ID, ENVELOPE_ID)).thenReturn(List.of());
        when(envelopeRepository.hasTransactionEntries(ENVELOPE_ID)).thenReturn(true);

        assertThatThrownBy(() -> envelopeService.delete(USER_ID, LEDGER_SLUG, ENVELOPE_ID))
                .isInstanceOf(EnvelopeHasTransactionsException.class);
    }

    @Test
    void allocate_upsertsAllocation() {
        var request = new AllocateEnvelopeRequest(2026, 3, new BigDecimal("500.00"), "March budget");
        var allocation = new EnvelopeAllocation("alloc-id", ENVELOPE_ID, 2026, 3, new BigDecimal("500.00"), "March budget", FIXED_NOW, FIXED_NOW);

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        // Stubbed on the fixed clock's instant: the timestamp must come from the injected Clock.
        when(allocationRepository.upsert(ENVELOPE_ID, 2026, 3, new BigDecimal("500.00"), "March budget", FIXED_NOW))
                .thenReturn(allocation);

        var result = envelopeService.allocate(USER_ID, LEDGER_SLUG, ENVELOPE_ID, request);

        assertThat(result.allocatedAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
    }

    @Test
    void getBalance_calculatesRolloverPlusAllocatedMinusSpent() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));

        // Current month: allocated 500, spent 300; no earlier activity -> rollover = 0
        when(allocationRepository.findMonthlyActivityByEnvelope(ENVELOPE_ID, 2026, 3))
                .thenReturn(List.of(activity(2026, 3, "500", "300")));

        var result = envelopeService.getBalance(USER_ID, LEDGER_SLUG, ENVELOPE_ID, 2026, 3);

        assertThat(result.rollover()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.allocated()).isEqualByComparingTo(new BigDecimal("500"));
        assertThat(result.spent()).isEqualByComparingTo(new BigDecimal("300"));
        assertThat(result.available()).isEqualByComparingTo(new BigDecimal("200"));
    }

    @Test
    void getBalance_withRolloverFromPreviousMonth() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));

        // February: allocated 400, spent 200 -> 200 rolls into March.
        when(allocationRepository.findMonthlyActivityByEnvelope(ENVELOPE_ID, 2026, 3))
                .thenReturn(List.of(
                        activity(2026, 2, "400", "200"),
                        activity(2026, 3, "500", "100")));

        var result = envelopeService.getBalance(USER_ID, LEDGER_SLUG, ENVELOPE_ID, 2026, 3);

        assertThat(result.rollover()).isEqualByComparingTo(new BigDecimal("200"));
        assertThat(result.allocated()).isEqualByComparingTo(new BigDecimal("500"));
        assertThat(result.spent()).isEqualByComparingTo(new BigDecimal("100"));
        assertThat(result.available()).isEqualByComparingTo(new BigDecimal("600"));
    }

    @Test
    void getBalance_overspentMonthClampsCarryButKeepsChain() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));

        // Jan avail 60, Feb overspends to -30 (clamps to 0), Mar avail 30 -> rolls into April.
        when(allocationRepository.findMonthlyActivityByEnvelope(ENVELOPE_ID, 2026, 4))
                .thenReturn(List.of(
                        activity(2026, 1, "100", "40"),
                        activity(2026, 2, "100", "190"),
                        activity(2026, 3, "50", "20")));

        var result = envelopeService.getBalance(USER_ID, LEDGER_SLUG, ENVELOPE_ID, 2026, 4);

        assertThat(result.rollover()).isEqualByComparingTo(new BigDecimal("30"));
        assertThat(result.available()).isEqualByComparingTo(new BigDecimal("30"));
    }

    @Test
    void getBalance_gapMonthBreaksRolloverChain() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));

        // January's 200 leftover must not survive the inactive February.
        when(allocationRepository.findMonthlyActivityByEnvelope(ENVELOPE_ID, 2026, 3))
                .thenReturn(List.of(
                        activity(2026, 1, "200", "0"),
                        activity(2026, 3, "50", "10")));

        var result = envelopeService.getBalance(USER_ID, LEDGER_SLUG, ENVELOPE_ID, 2026, 3);

        assertThat(result.rollover()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.available()).isEqualByComparingTo(new BigDecimal("40"));
    }

    @Test
    void getToBeBudgeted_calculatesIncomeMinusAllocated() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(allocationRepository.calculateIncomeForPeriod(LEDGER_ID, 2026, 3)).thenReturn(Map.of("USD", new BigDecimal("5000")));
        when(allocationRepository.sumAllocatedForPeriod(LEDGER_ID, 2026, 3)).thenReturn(Map.of("USD", new BigDecimal("3000")));

        var result = envelopeService.getToBeBudgeted(USER_ID, LEDGER_SLUG, 2026, 3);

        assertThat(result).containsOnlyKeys("USD");
        assertThat(result.get("USD")).isEqualByComparingTo("2000");
    }

    @Test
    void getToBeBudgeted_keepsCurrenciesApart_ledgerCurrencyFirst() {
        // A USD ledger with BRL and EUR activity: nothing is converted or summed across currencies.
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(allocationRepository.calculateIncomeForPeriod(LEDGER_ID, 2026, 3))
                .thenReturn(Map.of("EUR", new BigDecimal("300"), "BRL", new BigDecimal("1000")));
        when(allocationRepository.sumAllocatedForPeriod(LEDGER_ID, 2026, 3))
                .thenReturn(Map.of("BRL", new BigDecimal("400"), "USD", new BigDecimal("50")));

        var result = envelopeService.getToBeBudgeted(USER_ID, LEDGER_SLUG, 2026, 3);

        assertThat(result.sequencedKeySet()).containsExactly("USD", "BRL", "EUR");
        assertThat(result.get("USD")).isEqualByComparingTo("-50");
        assertThat(result.get("BRL")).isEqualByComparingTo("600");
        assertThat(result.get("EUR")).isEqualByComparingTo("300");
    }

    @Test
    void getToBeBudgeted_noActivity_isZeroInTheLedgerCurrency() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(allocationRepository.calculateIncomeForPeriod(LEDGER_ID, 2026, 3)).thenReturn(Map.of());
        when(allocationRepository.sumAllocatedForPeriod(LEDGER_ID, 2026, 3)).thenReturn(Map.of());

        var result = envelopeService.getToBeBudgeted(USER_ID, LEDGER_SLUG, 2026, 3);

        assertThat(result).containsOnlyKeys("USD");
        assertThat(result.get("USD")).isEqualByComparingTo("0");
    }

    @Test
    void getBudgetSummary_returnsBalanceForAllEnvelopes() {
        var envelope1 = new Envelope("env-1", "Groceries", null, "USD", EnvelopeType.EXPENSE, EnvelopeStatus.ACTIVE, Instant.now(), null, List.of());
        var envelope2 = new Envelope("env-2", "Rent", null, "USD", EnvelopeType.EXPENSE, EnvelopeStatus.ACTIVE, Instant.now(), null, List.of());

        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findAllByLedger(LEDGER_ID)).thenReturn(List.of(envelope1, envelope2));
        when(allocationRepository.findMonthlyActivityByLedger(LEDGER_ID, 2026, 3))
                .thenReturn(List.of(activity("env-1", 2026, 3, "100", "25")));

        var result = envelopeService.getBudgetSummary(USER_ID, LEDGER_SLUG, 2026, 3);

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().envelopeId()).isEqualTo("env-1");
        assertThat(result.getFirst().currency()).isEqualTo("USD");
        assertThat(result.getFirst().available()).isEqualByComparingTo(new BigDecimal("75"));
        assertThat(result.getLast().envelopeId()).isEqualTo("env-2");
        assertThat(result.getLast().available()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void getEnvelopeAccounts_returnsMappedAccountIds() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(envelopeRepository.findById(LEDGER_ID, ENVELOPE_ID)).thenReturn(Optional.of(createTestEnvelope()));
        when(mappingRepository.findByEnvelopeId(ENVELOPE_ID)).thenReturn(List.of(
                new EnvelopeAccountMapping("m1", ENVELOPE_ID, "acc-1"),
                new EnvelopeAccountMapping("m2", ENVELOPE_ID, "acc-2")
        ));

        var result = envelopeService.getEnvelopeAccounts(USER_ID, LEDGER_SLUG, ENVELOPE_ID);

        assertThat(result).containsExactly("acc-1", "acc-2");
    }

    @Test
    void getAllEnvelopeMappings_delegatesToRepository() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(mappingRepository.findAllMappingsForLedger(LEDGER_ID)).thenReturn(Map.of("acc-1", "env-1"));

        var result = envelopeService.getAllEnvelopeMappings(USER_ID, LEDGER_SLUG);

        assertThat(result).containsEntry("acc-1", "env-1");
    }

    private EnvelopeAllocationRepository.MonthlyActivity activity(int year, int month, String allocated, String spent) {
        return activity(ENVELOPE_ID, year, month, allocated, spent);
    }

    private EnvelopeAllocationRepository.MonthlyActivity activity(String envelopeId, int year, int month, String allocated, String spent) {
        return new EnvelopeAllocationRepository.MonthlyActivity(
                envelopeId, year, month, new BigDecimal(allocated), new BigDecimal(spent));
    }

    // --- copyEnvelopes ---

    private static final String SOURCE_ID = "source-ledger-id";
    private static final String SOURCE_SLUG = "source-ledger";

    private void givenSourceAndTargetLedgers() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(ledgerRepository.findRefBySlug(USER_ID, SOURCE_SLUG))
                .thenReturn(Optional.of(new LedgerRef(SOURCE_ID, SOURCE_SLUG, "USD")));
    }

    private static Envelope envelope(String id, String parentId, String name, EnvelopeType type) {
        return new Envelope(id, name, name + " notes", "USD", type, EnvelopeStatus.ACTIVE, FIXED_NOW, parentId,
                List.of());
    }

    private static AccountNode accountNode(String id, String parentId, String name) {
        return new AccountNode(id, parentId, name.toLowerCase(), name, null, "USD", AccountType.EXPENSE,
                AccountStatus.ACTIVE);
    }

    @Test
    void copyEnvelopes_mergesByName_andRelinksAccountsAtTheSamePath() {
        givenSourceAndTargetLedgers();
        when(envelopeRepository.findAllByLedger(SOURCE_ID)).thenReturn(List.of(
                envelope("s-food", null, "Food", EnvelopeType.EXPENSE),
                envelope("s-groc", "s-food", "Groceries", EnvelopeType.EXPENSE),
                envelope("s-pay", null, "Paycheck", EnvelopeType.INCOME)));
        when(envelopeRepository.findAllByLedger(LEDGER_ID)).thenReturn(List.of(
                envelope("t-food", null, "FOOD", EnvelopeType.EXPENSE)));
        when(envelopeRepository.create(eq(LEDGER_ID), any(Envelope.class))).thenAnswer(inv -> inv.getArgument(1));

        // Source links: groceries account -> Groceries, salary account -> Paycheck,
        // and one account the target does not have.
        when(mappingRepository.findAllMappingsForLedger(SOURCE_ID)).thenReturn(Map.of(
                "sa-groc", "s-groc", "sa-salary", "s-pay", "sa-misc", "s-food"));
        when(accountRepository.listAccountNodes(SOURCE_ID)).thenReturn(List.of(
                accountNode("sa-exp", null, "Expenses"),
                accountNode("sa-groc", "sa-exp", "Groceries"),
                accountNode("sa-salary", null, "Salary"),
                accountNode("sa-misc", null, "Misc")));
        when(accountRepository.listAccountNodes(LEDGER_ID)).thenReturn(List.of(
                accountNode("ta-exp", null, "Expenses"),
                accountNode("ta-groc", "ta-exp", "groceries"),
                accountNode("ta-salary", null, "Salary")));
        // The target's salary account is already linked; it keeps that link.
        when(mappingRepository.findAllMappingsForLedger(LEDGER_ID)).thenReturn(Map.of("ta-salary", "t-other"));

        var result = envelopeService.copyEnvelopes(USER_ID, LEDGER_SLUG, SOURCE_SLUG);

        assertThat(result).extracting(Envelope::name).containsExactly("Paycheck", "Groceries");
        var groceries = result.get(1);
        assertThat(groceries.parentEnvelopeId()).isEqualTo("t-food");
        assertThat(groceries.id()).isNotEqualTo("s-groc");
        assertThat(groceries.description()).isEqualTo("Groceries notes");
        assertThat(groceries.createdAt()).isEqualTo(FIXED_NOW);
        verify(mappingRepository).addMapping(groceries.id(), "ta-groc");
        verify(mappingRepository, times(1)).addMapping(any(), any());
        verifyNoInteractions(allocationRepository);
    }

    @Test
    void copyEnvelopes_withoutSourceLinks_readsNoAccounts() {
        givenSourceAndTargetLedgers();
        when(envelopeRepository.findAllByLedger(SOURCE_ID)).thenReturn(List.of(
                envelope("s-food", null, "Food", EnvelopeType.EXPENSE)));
        when(envelopeRepository.findAllByLedger(LEDGER_ID)).thenReturn(List.of());
        when(envelopeRepository.create(eq(LEDGER_ID), any(Envelope.class))).thenAnswer(inv -> inv.getArgument(1));
        when(mappingRepository.findAllMappingsForLedger(SOURCE_ID)).thenReturn(Map.of());

        var result = envelopeService.copyEnvelopes(USER_ID, LEDGER_SLUG, SOURCE_SLUG);

        assertThat(result).hasSize(1);
        verify(accountRepository, never()).listAccountNodes(any());
        verify(mappingRepository, never()).addMapping(any(), any());
    }

    @Test
    void copyEnvelopes_unknownOrForeignSource_throwsWithoutWriting() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
        when(ledgerRepository.findRefBySlug(USER_ID, "someone-elses")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> envelopeService.copyEnvelopes(USER_ID, LEDGER_SLUG, "someone-elses"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Source ledger not found");
        verify(envelopeRepository, never()).create(any(), any());
    }

    @Test
    void copyEnvelopes_fromItself_throwsWithoutWriting() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));

        assertThatThrownBy(() -> envelopeService.copyEnvelopes(USER_ID, LEDGER_SLUG, LEDGER_SLUG))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("itself");
        verify(envelopeRepository, never()).create(any(), any());
    }

    private LedgerRef createTestLedger() {
        return new LedgerRef(LEDGER_ID, LEDGER_SLUG, "USD");
    }

    private Envelope createTestEnvelope() {
        return new Envelope(ENVELOPE_ID, "Groceries", "Food budget", "USD", EnvelopeType.EXPENSE, EnvelopeStatus.ACTIVE, Instant.now(), null, List.of());
    }
}
