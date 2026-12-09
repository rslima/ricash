package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.configuration.InstrumentPriceProviderProperties;
import com.rslima.ricash.ledgers.LedgerAccess;
import com.rslima.ricash.ledgers.ProviderItemCounter;
import com.rslima.ricash.ledgers.ProviderItemCounter.Job;
import com.rslima.ricash.ledgers.ProviderItemCounter.Result;

import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RequiredArgsConstructor
@Slf4j
public class InstrumentPriceServiceBean implements InstrumentPriceService {

    private final InstrumentPriceRepository instrumentPriceRepository;
    private final InstrumentRepository instrumentRepository;
    private final LedgerAccess ledgerAccess;
    private final EodhdPriceService eodhdPriceService;
    private final InstrumentPriceProviderProperties properties;
    private final Clock clock;
    private final ProviderItemCounter providerItems;

    private static final int PRICE_SCALE = 6;
    private static final String SOURCE_EODHD = "EODHD";

    /** Sanity floor for backfill requests; no provider serves prices before this anyway. */
    private static final LocalDate EPOCH_FLOOR = LocalDate.of(1970, 1, 1);

    @Override
    public Page<InstrumentPrice> listByInstrument(String userId, String ledgerSlug, String instrumentId, Pageable pageable) {
        requireInstrumentInLedger(userId, ledgerSlug, instrumentId);
        return instrumentPriceRepository.findByInstrumentId(instrumentId, pageable);
    }

    @Override
    public List<InstrumentPrice> history(String userId, String ledgerSlug, String instrumentId, LocalDate since) {
        final var instrument = requireInstrumentInLedger(userId, ledgerSlug, instrumentId);
        return instrumentPriceRepository.findHistory(instrument.ledgerId(), instrument.id(), since);
    }

    @Override
    public Page<InstrumentPrice> listByLedger(String userId, String ledgerSlug, Pageable pageable) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return instrumentPriceRepository.findByLedgerId(ledger.id(), pageable);
    }

    @Override
    public List<InstrumentPrice> getLatestPricesByLedger(String ledgerId) {
        return instrumentPriceRepository.findLatestPricesByLedgerId(ledgerId);
    }

    @Override
    @Transactional
    public InstrumentPrice savePrice(String userId, String ledgerSlug, String instrumentId,
                                     BigDecimal price, LocalDate effectiveDate, String source) {
        requireInstrumentInLedger(userId, ledgerSlug, instrumentId);

        if (price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Price must be positive: " + price);
        }

        InstrumentPrice instrumentPrice = new InstrumentPrice(
            UuidCreator.getTimeOrderedEpoch().toString(),
            instrumentId,
            price.setScale(PRICE_SCALE, RoundingMode.HALF_UP),
            effectiveDate,
            source,
            Instant.now(clock)
        );

        final var saved = instrumentPriceRepository.save(instrumentPrice);
        log.info("Saved {} price for instrument {} on {}", source, instrumentId, effectiveDate);
        return saved;
    }

    // Deliberately NOT @Transactional: the provider performs several sequential
    // HTTP calls and must not hold a pooled DB connection while doing so. Each
    // repository save is a single atomic upsert and the operation is idempotent,
    // so an interrupted backfill simply completes on the next fetch.
    @Override
    public InstrumentPrice fetchPrices(String userId, String ledgerSlug, String instrumentId, LocalDate from) {
        final var instrument = requireInstrumentInLedger(userId, ledgerSlug, instrumentId);

        if (instrument.isin() == null || instrument.isin().isBlank()) {
            throw new IllegalArgumentException(
                "Instrument %s has no ISIN; set one before fetching prices".formatted(instrument.symbol()));
        }
        if (from != null && from.isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("Cannot backfill prices from a future date: " + from);
        }
        if (from != null && from.isBefore(EPOCH_FLOOR)) {
            throw new IllegalArgumentException("Cannot backfill prices from before %s: %s".formatted(EPOCH_FLOOR, from));
        }

        List<InstrumentPrice> saved = saveQuotes(instrument, fetchQuotes(instrument, from));
        if (saved.isEmpty()) {
            throw new InstrumentPriceNotAvailableException(instrument.symbol(), instrument.isin());
        }
        return saved.getLast();
    }

    /**
     * Fetches each ISIN once per currency, however many ledgers hold it, and
     * saves the quotes to every active instrument sharing that listing. The
     * currency stays in the key because it picks the EODHD listing: the same
     * ISIN in another currency is a different quote stream.
     */
    @Override
    public int refreshAllActivePrices() {
        List<Instrument> instruments = instrumentRepository.findAllActiveWithIsinSystemWide();
        Map<String, List<Instrument>> byListing = new LinkedHashMap<>();
        for (Instrument instrument : instruments) {
            byListing.computeIfAbsent(listingKey(instrument), key -> new ArrayList<>()).add(instrument);
        }
        log.info("Refreshing prices for {} active instrument(s) with an ISIN ({} distinct ISIN/currency listing(s))",
            instruments.size(), byListing.size());

        int refreshed = 0;
        boolean first = true;
        for (List<Instrument> sharing : byListing.values()) {
            if (!first && !throttle()) {
                break;
            }
            first = false;

            final var representative = sharing.getFirst();
            final List<EodhdPriceService.Quote> quotes;
            try {
                quotes = fetchQuotes(representative, null);
            } catch (RuntimeException e) {
                log.warn("Failed to fetch prices for ISIN {} in {}: {}",
                    representative.isin(), representative.currency(), e.getMessage());
                providerItems.count(Job.INSTRUMENT_PRICE_REFRESH, Result.FAILED, sharing.size());
                continue;
            }
            if (quotes.isEmpty()) {
                log.warn("No price available for ISIN {} in {} ({} instrument(s))",
                    representative.isin(), representative.currency(), sharing.size());
                providerItems.count(Job.INSTRUMENT_PRICE_REFRESH, Result.UNAVAILABLE, sharing.size());
                continue;
            }

            for (Instrument instrument : sharing) {
                try {
                    saveQuotes(instrument, quotes);
                    refreshed++;
                    providerItems.count(Job.INSTRUMENT_PRICE_REFRESH, Result.REFRESHED);
                } catch (RuntimeException e) {
                    // E.g. the instrument was deleted mid-sweep; the others still get their prices.
                    log.warn("Failed to save prices for instrument {} (ISIN {}): {}",
                        instrument.id(), instrument.isin(), e.getMessage());
                    providerItems.count(Job.INSTRUMENT_PRICE_REFRESH, Result.FAILED);
                }
            }
        }
        return refreshed;
    }

    private String listingKey(Instrument instrument) {
        return instrument.isin().strip().toUpperCase(Locale.ROOT)
            + "|" + instrument.currency().toUpperCase(Locale.ROOT);
    }

    /** The provider's quotes for the instrument's listing, without non-positive prices. */
    private List<EodhdPriceService.Quote> fetchQuotes(Instrument instrument, LocalDate from) {
        return eodhdPriceService.fetchQuotes(instrument.isin(), instrument.currency(), from)
            .stream()
            .filter(quote -> quote.price().compareTo(BigDecimal.ZERO) > 0)
            .toList();
    }

    private List<InstrumentPrice> saveQuotes(Instrument instrument, List<EodhdPriceService.Quote> quotes) {
        List<InstrumentPrice> saved = quotes.stream()
            .map(quote -> instrumentPriceRepository.save(new InstrumentPrice(
                UuidCreator.getTimeOrderedEpoch().toString(),
                instrument.id(),
                quote.price().setScale(PRICE_SCALE, RoundingMode.HALF_UP),
                quote.date(),
                SOURCE_EODHD,
                Instant.now(clock)
            )))
            .toList();

        log.info("Upserted {} price(s) for instrument {} from {}",
            saved.size(), instrument.symbol(), SOURCE_EODHD);
        return saved;
    }

    /** Pauses between provider calls in the sweep; false when interrupted (abort). */
    private boolean throttle() {
        long millis = properties.refreshThrottleMillis();
        if (millis <= 0) {
            return true;
        }
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Instrument price refresh interrupted; aborting sweep");
            return false;
        }
    }

    @Override
    @Transactional
    public void delete(String userId, String ledgerSlug, String priceId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        int deleted = instrumentPriceRepository.deleteById(ledger.id(), priceId);
        if (deleted == 0) {
            throw new InstrumentPriceNotFoundException(priceId);
        }
        log.info("Deleted instrument price {} in ledger {}", priceId, ledger.slug());
    }

    private Instrument requireInstrumentInLedger(String userId, String ledgerSlug, String instrumentId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return instrumentRepository.findById(ledger.id(), instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
    }
}
