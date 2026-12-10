package com.rslima.ricash.ledgers;

import com.rslima.ricash.ledgers.accounts.AccountService;
import com.rslima.ricash.ledgers.envelopes.EnvelopeService;
import com.rslima.ricash.ledgers.instruments.InstrumentService;
import com.rslima.ricash.users.User;
import com.rslima.ricash.users.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.ZoneOffset;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerServiceBeanTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-01-15T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private LedgerRepository ledgerRepository;

    @Spy
    private SlugService slugService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccountService accountService;

    @Mock
    private EnvelopeService envelopeService;

    @Mock
    private InstrumentService instrumentService;

    private LedgerServiceBean ledgerService;

    private static final String USER_ID = "test-user";
    private static final String LEDGER_ID = "01234567-89ab-cdef-0123-456789abcdef";
    private static final String LEDGER_SLUG = "test-ledger";

    @BeforeEach
    void setUp() {
        ledgerService = new LedgerServiceBean(ledgerRepository, slugService, userRepository, accountService,
                envelopeService, instrumentService, new LedgerAccess(ledgerRepository), CLOCK);
    }

    @Test
    void delete_deletesTheOwnedLedger() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG))
                .thenReturn(Optional.of(new LedgerRef(LEDGER_ID, LEDGER_SLUG, "BRL")));

        ledgerService.delete(USER_ID, LEDGER_SLUG);

        verify(ledgerRepository).deleteAll(List.of(LEDGER_ID));
    }

    @Test
    void delete_unknownOrForeignSlug_isNotFound_andDeletesNothing() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ledgerService.delete(USER_ID, LEDGER_SLUG))
                .isInstanceOf(LedgerNotFoundException.class);
        verify(ledgerRepository, never()).deleteAll(any());
    }

    @Test
    void deleteAllOwnedBy_deletesEveryLedgerOfTheUser_inOneCall() {
        when(ledgerRepository.findIdsByUser(USER_ID)).thenReturn(List.of("ledger-1", "ledger-2"));

        assertThat(ledgerService.deleteAllOwnedBy(USER_ID)).isEqualTo(2);

        verify(ledgerRepository).deleteAll(List.of("ledger-1", "ledger-2"));
    }

    @Test
    void listUserLedgers_delegatesToRepository() {
        var pageRequest = PageRequest.of(0, 20);
        var ledger = createTestLedger();
        var page = new PageImpl<>(List.of(ledger), pageRequest, 1);

        when(ledgerRepository.listUserLedgers(USER_ID, pageRequest)).thenReturn(page);

        var result = ledgerService.listUserLedgers(USER_ID, pageRequest);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().getFirst().id()).isEqualTo(LEDGER_ID);
        verify(ledgerRepository).listUserLedgers(USER_ID, pageRequest);
    }

    @Test
    void findBySlug_delegatesToRepository() {
        var ledger = createTestLedger();

        when(ledgerRepository.findBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(ledger));

        var result = ledgerService.findBySlug(USER_ID, LEDGER_SLUG);

        assertThat(result).isPresent();
        assertThat(result.get().id()).isEqualTo(LEDGER_ID);
        verify(ledgerRepository).findBySlug(USER_ID, LEDGER_SLUG);
    }

    @Test
    void findBySlug_whenNotFound_returnsEmpty() {
        when(ledgerRepository.findBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.empty());

        var result = ledgerService.findBySlug(USER_ID, LEDGER_SLUG);

        assertThat(result).isEmpty();
    }

    @Test
    void create_generatesUUIDv7AndTimestampAndSlug() {
        var request = new CreateLedgerRequest("New Ledger", "Description", "EUR", null, null, null);
        var captor = ArgumentCaptor.forClass(Ledger.class);

        when(slugService.slugify("New Ledger")).thenReturn("new-ledger");
        when(ledgerRepository.existsBySlug(any(), any())).thenReturn(false);
        when(ledgerRepository.create(any(Ledger.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = ledgerService.create(USER_ID, request);

        verify(ledgerRepository).create(captor.capture());
        var capturedLedger = captor.getValue();

        assertThat(capturedLedger.id()).isNotNull();
        assertThat(capturedLedger.id()).hasSize(36); // UUID format
        assertThat(capturedLedger.userId()).isEqualTo(USER_ID);
        assertThat(capturedLedger.slug()).isEqualTo("new-ledger");
        assertThat(capturedLedger.name()).isEqualTo("New Ledger");
        assertThat(capturedLedger.description()).isEqualTo("Description");
        assertThat(capturedLedger.currency()).isEqualTo("EUR");
        assertThat(capturedLedger.createdAt()).isEqualTo(FIXED_NOW);
        assertThat(capturedLedger.accounts()).isEmpty();

        assertThat(result).isEqualTo(capturedLedger);
        verify(accountService, never()).copyAccounts(any(), any(), any());
    }

    @Test
    void create_withCopyAccountsFrom_copiesIntoNewLedgerAndReturnsItWithAccounts() {
        var request = new CreateLedgerRequest("New Ledger", null, "EUR", "old-ledger", null, null);
        var reloaded = createTestLedger();

        when(ledgerRepository.findRefBySlug(USER_ID, "old-ledger"))
                .thenReturn(Optional.of(new LedgerRef("old-id", "old-ledger", "EUR")));
        when(slugService.slugify("New Ledger")).thenReturn("new-ledger");
        when(ledgerRepository.existsBySlug(any(), any())).thenReturn(false);
        when(ledgerRepository.create(any(Ledger.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(ledgerRepository.findBySlug(USER_ID, "new-ledger")).thenReturn(Optional.of(reloaded));

        var result = ledgerService.create(USER_ID, request);

        verify(accountService).copyAccounts(USER_ID, "new-ledger", "old-ledger");
        assertThat(result).isSameAs(reloaded);
    }

    @Test
    void create_copyingEverything_copiesAccountsBeforeEnvelopes() {
        var request = new CreateLedgerRequest("New Ledger", null, "EUR", "old-ledger", "old-ledger", "old-ledger");

        when(ledgerRepository.findRefBySlug(USER_ID, "old-ledger"))
                .thenReturn(Optional.of(new LedgerRef("old-id", "old-ledger", "EUR")));
        when(slugService.slugify("New Ledger")).thenReturn("new-ledger");
        when(ledgerRepository.existsBySlug(any(), any())).thenReturn(false);
        when(ledgerRepository.create(any(Ledger.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(ledgerRepository.findBySlug(USER_ID, "new-ledger")).thenReturn(Optional.of(createTestLedger()));

        ledgerService.create(USER_ID, request);

        // One ownership lookup for the shared source.
        verify(ledgerRepository, times(1)).findRefBySlug(USER_ID, "old-ledger");
        var order = inOrder(accountService, instrumentService, envelopeService);
        order.verify(accountService).copyAccounts(USER_ID, "new-ledger", "old-ledger");
        order.verify(instrumentService).copyInstruments(USER_ID, "new-ledger", "old-ledger");
        order.verify(envelopeService).copyEnvelopes(USER_ID, "new-ledger", "old-ledger");
    }

    @Test
    void create_withUnknownCopyEnvelopesFrom_throwsBeforeWriting() {
        var request = new CreateLedgerRequest("New Ledger", null, "EUR", null, "not-mine", null);

        when(ledgerRepository.findRefBySlug(USER_ID, "not-mine")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ledgerService.create(USER_ID, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Source ledger not found");
        verify(ledgerRepository, never()).create(any());
        verify(envelopeService, never()).copyEnvelopes(any(), any(), any());
    }

    @Test
    void create_withUnknownCopyAccountsFrom_throwsBeforeWriting() {
        var request = new CreateLedgerRequest("New Ledger", null, "EUR", "not-mine", null, null);

        when(ledgerRepository.findRefBySlug(USER_ID, "not-mine")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ledgerService.create(USER_ID, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Source ledger not found");
        verify(userRepository, never()).create(any());
        verify(ledgerRepository, never()).create(any());
        verify(accountService, never()).copyAccounts(any(), any(), any());
    }

    @Test
    void create_withNullDescription_createsLedger() {
        var request = new CreateLedgerRequest("New Ledger", null, "EUR", null, null, null);

        when(slugService.slugify("New Ledger")).thenReturn("new-ledger");
        when(ledgerRepository.existsBySlug(any(), any())).thenReturn(false);
        when(ledgerRepository.create(any(Ledger.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = ledgerService.create(USER_ID, request);

        assertThat(result.description()).isNull();
    }

    @Test
    void create_generatesUniqueIds() {
        var request = new CreateLedgerRequest("Ledger", "Description", "USD", null, null, null);

        when(slugService.slugify("Ledger")).thenReturn("ledger");
        when(ledgerRepository.existsBySlug(any(), any())).thenReturn(false);
        when(ledgerRepository.create(any(Ledger.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result1 = ledgerService.create(USER_ID, request);
        var result2 = ledgerService.create(USER_ID, request);

        assertThat(result1.id()).isNotEqualTo(result2.id());
    }

    @Test
    void create_createsUserWhenNotFound() {
        var request = new CreateLedgerRequest("New Ledger", "Description", "EUR", null, null, null);

        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());
        when(slugService.slugify("New Ledger")).thenReturn("new-ledger");
        when(ledgerRepository.existsBySlug(any(), any())).thenReturn(false);
        when(ledgerRepository.create(any(Ledger.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ledgerService.create(USER_ID, request);

        verify(userRepository).create(USER_ID);
    }

    @Test
    void create_doesNotCreateUserWhenAlreadyExists() {
        var request = new CreateLedgerRequest("New Ledger", "Description", "EUR", null, null, null);

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(new User(USER_ID)));
        when(slugService.slugify("New Ledger")).thenReturn("new-ledger");
        when(ledgerRepository.existsBySlug(any(), any())).thenReturn(false);
        when(ledgerRepository.create(any(Ledger.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ledgerService.create(USER_ID, request);

        verify(userRepository, never()).create(any());
    }

    private Ledger createTestLedger() {
        return new Ledger(LEDGER_ID, USER_ID, LEDGER_SLUG, "Test Ledger", "Test Description", "USD", Instant.now(), List.of());
    }
}
