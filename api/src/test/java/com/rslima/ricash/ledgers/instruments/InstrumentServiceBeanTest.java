package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.configuration.InstrumentPriceProviderProperties;
import com.rslima.ricash.ledgers.LedgerRef;
import com.rslima.ricash.ledgers.LedgerAccess;
import com.rslima.ricash.ledgers.LedgerNotFoundException;
import com.rslima.ricash.ledgers.LedgerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.ZoneOffset;
import java.time.Clock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InstrumentServiceBeanTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-01-15T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private InstrumentRepository instrumentRepository;

    @Mock
    private InstrumentPriceRepository instrumentPriceRepository;

    @Mock
    private LedgerRepository ledgerRepository;

    private InstrumentServiceBean instrumentService;

    private static final String USER_ID = "test-user";
    private static final String LEDGER_ID = "ledger-id";
    private static final String LEDGER_SLUG = "test-ledger";
    private static final String INSTRUMENT_ID = "instrument-id";
    private static final int LISTING_LIMIT = 2;
    private static final Set<PriceListing> LISTINGS_AT_LIMIT = Set.of(
            new PriceListing("US0378331005", "USD"), new PriceListing("IE00B4L5Y983", "USD"));

    @BeforeEach
    void setUp() {
        instrumentService = new InstrumentServiceBean(instrumentRepository, instrumentPriceRepository,
                new LedgerAccess(ledgerRepository), new InstrumentPriceProviderProperties(null, null, null, LISTING_LIMIT),
                CLOCK);
    }

    private void givenLedgerExists() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.of(createTestLedger()));
    }

    @Test
    void create_validInstrumentWithUppercaseSymbol() {
        givenLedgerExists();
        when(instrumentRepository.findByLedgerIdAndSymbol(LEDGER_ID, "petr4")).thenReturn(Optional.empty());
        when(instrumentRepository.save(any(Instrument.class))).thenAnswer(inv -> inv.getArgument(0));

        var result = instrumentService.create(USER_ID, LEDGER_SLUG, "petr4", "Petrobras PN", InstrumentType.STOCK, "brl", "B3", null);

        assertThat(result.symbol()).isEqualTo("PETR4");
        assertThat(result.currency()).isEqualTo("BRL");
        assertThat(result.status()).isEqualTo(InstrumentStatus.ACTIVE);
        assertThat(result.id()).isNotNull().hasSize(36);
        assertThat(result.ledgerId()).isEqualTo(LEDGER_ID);

        var captor = ArgumentCaptor.forClass(Instrument.class);
        verify(instrumentRepository).save(captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("Petrobras PN");
    }

    @Test
    void create_duplicateSymbol_throws() {
        givenLedgerExists();
        var existing = createTestInstrument();
        when(instrumentRepository.findByLedgerIdAndSymbol(LEDGER_ID, "PETR4")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> instrumentService.create(USER_ID, LEDGER_SLUG, "PETR4", "Petrobras", InstrumentType.STOCK, "BRL", "B3", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void create_unknownLedger_throwsNotFound() {
        when(ledgerRepository.findRefBySlug(USER_ID, LEDGER_SLUG)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> instrumentService.create(USER_ID, LEDGER_SLUG, "PETR4", "Petrobras", InstrumentType.STOCK, "BRL", "B3", null))
                .isInstanceOf(LedgerNotFoundException.class);
    }

    @Test
    void update_existingInstrument() {
        givenLedgerExists();
        var existing = createTestInstrument();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID)).thenReturn(Optional.of(existing));
        when(instrumentRepository.update(any(Instrument.class))).thenAnswer(inv -> inv.getArgument(0));

        var result = instrumentService.update(USER_ID, LEDGER_SLUG, INSTRUMENT_ID, "PETR4", "Updated Name", InstrumentType.STOCK, "BRL", "B3", null, InstrumentStatus.ACTIVE);

        assertThat(result.name()).isEqualTo("Updated Name");
        assertThat(result.symbol()).isEqualTo("PETR4");
    }

    @Test
    void update_notFoundInLedger_throwsInstrumentNotFound() {
        givenLedgerExists();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> instrumentService.update(USER_ID, LEDGER_SLUG, INSTRUMENT_ID, "PETR4", "Name", InstrumentType.STOCK, "BRL", null, null, InstrumentStatus.ACTIVE))
                .isInstanceOf(InstrumentNotFoundException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void update_symbolConflict_throws() {
        givenLedgerExists();
        var existing = createTestInstrument();
        var conflict = new Instrument("other-id", LEDGER_ID, "VALE3", "Vale", InstrumentType.STOCK, "BRL", "B3", null, InstrumentStatus.ACTIVE, Instant.now());
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID)).thenReturn(Optional.of(existing));
        when(instrumentRepository.findByLedgerIdAndSymbol(LEDGER_ID, "VALE3")).thenReturn(Optional.of(conflict));

        assertThatThrownBy(() -> instrumentService.update(USER_ID, LEDGER_SLUG, INSTRUMENT_ID, "VALE3", "Changed", InstrumentType.STOCK, "BRL", null, null, InstrumentStatus.ACTIVE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void find_scopesLookupToCallersLedger() {
        givenLedgerExists();
        var instrument = createTestInstrument();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID)).thenReturn(Optional.of(instrument));

        var result = instrumentService.find(USER_ID, LEDGER_SLUG, INSTRUMENT_ID);

        assertThat(result).isPresent();
        assertThat(result.get().id()).isEqualTo(INSTRUMENT_ID);
    }

    @Test
    void delete_scopesDeleteToCallersLedger() {
        givenLedgerExists();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID)).thenReturn(Optional.of(createTestInstrument()));

        instrumentService.delete(USER_ID, LEDGER_SLUG, INSTRUMENT_ID);

        verify(instrumentRepository).deleteById(LEDGER_ID, INSTRUMENT_ID);
    }

    @Test
    void delete_foreignInstrument_throwsInstrumentNotFound() {
        givenLedgerExists();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> instrumentService.delete(USER_ID, LEDGER_SLUG, INSTRUMENT_ID))
                .isInstanceOf(InstrumentNotFoundException.class);
    }

    // --- copyInstruments ---

    private static final String SOURCE_ID = "source-ledger-id";
    private static final String SOURCE_SLUG = "source-ledger";

    private void givenSourceAndTargetLedgers() {
        givenLedgerExists();
        when(ledgerRepository.findRefBySlug(USER_ID, SOURCE_SLUG))
                .thenReturn(Optional.of(new LedgerRef(SOURCE_ID, SOURCE_SLUG, "BRL")));
    }

    private static Instrument instrument(String id, String ledgerId, String symbol) {
        return new Instrument(id, ledgerId, symbol, symbol + " name", InstrumentType.STOCK, "BRL", "B3",
                "BRPETRACNPR6", InstrumentStatus.ACTIVE, Instant.parse("2025-01-01T00:00:00Z"));
    }

    private static InstrumentPrice price(String instrumentId, String date, String value) {
        return new InstrumentPrice("p-" + date, instrumentId, new BigDecimal(value), LocalDate.parse(date), "EODHD",
                Instant.parse("2025-01-01T00:00:00Z"));
    }

    @Test
    void copyInstruments_copiesMissingOnesWithPriceHistory_andSkipsExistingSymbols() {
        givenSourceAndTargetLedgers();
        when(instrumentRepository.findAllByLedgerId(SOURCE_ID)).thenReturn(List.of(
                instrument("s-petr", SOURCE_ID, "PETR4"),
                instrument("s-vale", SOURCE_ID, "VALE3")));
        when(instrumentRepository.findAllByLedgerId(LEDGER_ID)).thenReturn(List.of(
                instrument("t-vale", LEDGER_ID, "vale3")));
        when(instrumentRepository.save(any(Instrument.class))).thenAnswer(inv -> inv.getArgument(0));
        when(instrumentPriceRepository.findAllByInstrumentId(SOURCE_ID, "s-petr")).thenReturn(List.of(
                price("s-petr", "2026-01-02", "37.10"),
                price("s-petr", "2026-01-05", "37.80")));

        var result = instrumentService.copyInstruments(USER_ID, LEDGER_SLUG, SOURCE_SLUG);

        assertThat(result).hasSize(1);
        var copy = result.getFirst();
        assertThat(copy.id()).isNotEqualTo("s-petr");
        assertThat(copy.ledgerId()).isEqualTo(LEDGER_ID);
        assertThat(copy.symbol()).isEqualTo("PETR4");
        assertThat(copy.isin()).isEqualTo("BRPETRACNPR6");
        assertThat(copy.createdAt()).isEqualTo(FIXED_NOW);

        var prices = ArgumentCaptor.forClass(InstrumentPrice.class);
        verify(instrumentPriceRepository, times(2)).save(prices.capture());
        assertThat(prices.getAllValues()).allSatisfy(p -> {
            assertThat(p.instrumentId()).isEqualTo(copy.id());
            assertThat(p.id()).doesNotStartWith("p-");
            assertThat(p.source()).isEqualTo("EODHD");
        });
        assertThat(prices.getAllValues()).extracting(InstrumentPrice::price)
                .containsExactly(new BigDecimal("37.10"), new BigDecimal("37.80"));
        // The skipped VALE3 keeps the target's own prices.
        verify(instrumentPriceRepository, never()).findAllByInstrumentId(SOURCE_ID, "s-vale");
    }

    @Test
    void copyInstruments_unknownOrForeignSource_throwsWithoutWriting() {
        givenLedgerExists();
        when(ledgerRepository.findRefBySlug(USER_ID, "someone-elses")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> instrumentService.copyInstruments(USER_ID, LEDGER_SLUG, "someone-elses"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Source ledger not found");
        verify(instrumentRepository, never()).save(any());
    }

    @Test
    void copyInstruments_fromItself_throwsWithoutWriting() {
        givenLedgerExists();

        assertThatThrownBy(() -> instrumentService.copyInstruments(USER_ID, LEDGER_SLUG, LEDGER_SLUG))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("itself");
        verify(instrumentRepository, never()).save(any());
    }

    // --- ISIN normalization and the per-user listing limit ---

    private void givenNewSymbol() {
        givenLedgerExists();
        when(instrumentRepository.findByLedgerIdAndSymbol(any(), any())).thenReturn(Optional.empty());
    }

    private void givenSavesEcho() {
        when(instrumentRepository.save(any(Instrument.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Instrument existing(String isin, String currency, InstrumentStatus status) {
        return new Instrument(INSTRUMENT_ID, LEDGER_ID, "PETR4", "Petrobras PN", InstrumentType.STOCK, currency, "B3",
                isin, status, Instant.now());
    }

    @Test
    void create_storesTheIsinUppercaseAndStripped_andBlankAsNone() {
        givenNewSymbol();
        givenSavesEcho();

        var withIsin = instrumentService.create(USER_ID, LEDGER_SLUG, "PETR4", "Petrobras PN", InstrumentType.STOCK,
                "BRL", "B3", " brpetracnpr6 ");
        var blank = instrumentService.create(USER_ID, LEDGER_SLUG, "VALE3", "Vale ON", InstrumentType.STOCK,
                "BRL", "B3", "  ");

        assertThat(withIsin.isin()).isEqualTo("BRPETRACNPR6");
        assertThat(blank.isin()).isNull();
    }

    @Test
    void create_newListingAtTheLimit_throwsWithoutSaving() {
        givenNewSymbol();
        when(instrumentRepository.findActivePriceListingsOfUser(anyString(), anyString())).thenReturn(LISTINGS_AT_LIMIT);

        assertThatThrownBy(() -> instrumentService.create(USER_ID, LEDGER_SLUG, "PETR4", "Petrobras PN",
                InstrumentType.STOCK, "BRL", "B3", "BRPETRACNPR6"))
                .isInstanceOf(PriceListingLimitException.class)
                .hasMessageContaining("2 ISINs");
        verify(instrumentRepository, never()).save(any());
    }

    @Test
    void create_listingTheUserAlreadyFetches_isAllowedAtTheLimit() {
        givenNewSymbol();
        givenSavesEcho();
        when(instrumentRepository.findActivePriceListingsOfUser(anyString(), anyString())).thenReturn(LISTINGS_AT_LIMIT);

        var created = instrumentService.create(USER_ID, LEDGER_SLUG, "AAPL", "Apple", InstrumentType.STOCK,
                "usd", "NASDAQ", "us0378331005");

        assertThat(created.isin()).isEqualTo("US0378331005");
    }

    @Test
    void create_withoutIsin_isAllowedAtTheLimit() {
        givenNewSymbol();
        givenSavesEcho();

        instrumentService.create(USER_ID, LEDGER_SLUG, "PETR4", "Petrobras PN", InstrumentType.STOCK, "BRL", "B3", null);

        verify(instrumentRepository, never()).findActivePriceListingsOfUser(any(), any());
        verify(instrumentRepository).save(any());
    }

    @Test
    void update_keepingItsListing_isAllowedOverTheLimit() {
        givenLedgerExists();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID))
                .thenReturn(Optional.of(existing("BRPETRACNPR6", "BRL", InstrumentStatus.ACTIVE)));
        when(instrumentRepository.update(any(Instrument.class))).thenAnswer(inv -> inv.getArgument(0));

        instrumentService.update(USER_ID, LEDGER_SLUG, INSTRUMENT_ID, "PETR4", "Renamed", InstrumentType.STOCK,
                "brl", "B3", "brpetracnpr6", InstrumentStatus.ACTIVE);

        verify(instrumentRepository, never()).findActivePriceListingsOfUser(any(), any());
        verify(instrumentRepository).update(any());
    }

    @Test
    void update_reactivatingAtTheLimit_throwsWithoutWriting() {
        givenLedgerExists();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID))
                .thenReturn(Optional.of(existing("BRPETRACNPR6", "BRL", InstrumentStatus.INACTIVE)));
        when(instrumentRepository.findActivePriceListingsOfUser(USER_ID, INSTRUMENT_ID)).thenReturn(LISTINGS_AT_LIMIT);

        assertThatThrownBy(() -> instrumentService.update(USER_ID, LEDGER_SLUG, INSTRUMENT_ID, "PETR4", "Petrobras PN",
                InstrumentType.STOCK, "BRL", "B3", "BRPETRACNPR6", InstrumentStatus.ACTIVE))
                .isInstanceOf(PriceListingLimitException.class);
        verify(instrumentRepository, never()).update(any());
    }

    @Test
    void update_changingTheIsinAtTheLimit_throws_butRemovingItIsAllowed() {
        givenLedgerExists();
        when(instrumentRepository.findById(LEDGER_ID, INSTRUMENT_ID))
                .thenReturn(Optional.of(existing("BRPETRACNPR6", "BRL", InstrumentStatus.ACTIVE)));
        when(instrumentRepository.findActivePriceListingsOfUser(USER_ID, INSTRUMENT_ID)).thenReturn(LISTINGS_AT_LIMIT);
        when(instrumentRepository.update(any(Instrument.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> instrumentService.update(USER_ID, LEDGER_SLUG, INSTRUMENT_ID, "PETR4", "Petrobras PN",
                InstrumentType.STOCK, "BRL", "B3", "BRVALEACNOR0", InstrumentStatus.ACTIVE))
                .isInstanceOf(PriceListingLimitException.class);

        var updated = instrumentService.update(USER_ID, LEDGER_SLUG, INSTRUMENT_ID, "PETR4", "Petrobras PN",
                InstrumentType.STOCK, "BRL", "B3", "", InstrumentStatus.ACTIVE);
        assertThat(updated.isin()).isNull();
    }

    private LedgerRef createTestLedger() {
        return new LedgerRef(LEDGER_ID, LEDGER_SLUG, "BRL");
    }

    private Instrument createTestInstrument() {
        return new Instrument(INSTRUMENT_ID, LEDGER_ID, "PETR4", "Petrobras PN", InstrumentType.STOCK, "BRL", "B3", null, InstrumentStatus.ACTIVE, Instant.now());
    }
}
