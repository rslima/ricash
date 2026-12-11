package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.configuration.InstrumentPriceProviderProperties;
import com.rslima.ricash.ledgers.LedgerAccess;

import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Slf4j
public class InstrumentServiceBean implements InstrumentService {

    private final InstrumentRepository instrumentRepository;
    private final InstrumentPriceRepository instrumentPriceRepository;
    private final LedgerAccess ledgerAccess;
    private final InstrumentPriceProviderProperties priceProviderProperties;
    private final Clock clock;

    @Override
    public Optional<Instrument> find(String userId, String ledgerSlug, String instrumentId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return instrumentRepository.findById(ledger.id(), instrumentId);
    }

    @Override
    public Page<Instrument> listByLedger(String userId, String ledgerSlug, Pageable pageable) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return instrumentRepository.findByLedgerId(ledger.id(), pageable);
    }

    @Override
    public List<Instrument> listAllByLedger(String userId, String ledgerSlug) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);
        return instrumentRepository.findAllByLedgerId(ledger.id());
    }

    @Override
    @Transactional
    public Instrument create(String userId, String ledgerSlug, String symbol, String name, InstrumentType type,
                             String currency, String market, String isin) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        // Check for duplicate symbol in same ledger
        Optional<Instrument> existing = instrumentRepository.findByLedgerIdAndSymbol(ledger.id(), symbol);
        if (existing.isPresent()) {
            throw new IllegalArgumentException("Instrument with symbol " + symbol + " already exists in this ledger");
        }

        Instrument instrument = new Instrument(
            UuidCreator.getTimeOrderedEpoch().toString(),
            ledger.id(),
            symbol.toUpperCase(),
            name,
            type,
            currency.toUpperCase(),
            market,
            normalizeIsin(isin),
            InstrumentStatus.ACTIVE,
            Instant.now(clock)
        );
        requireWithinListingLimit(userId, instrument);

        final var created = instrumentRepository.save(instrument);
        log.info("Created instrument {} ({}) in ledger {}", created.id(), created.symbol(), ledger.slug());
        return created;
    }

    @Override
    @Transactional
    public List<Instrument> copyInstruments(String userId, String ledgerSlug, String sourceLedgerSlug) {
        final var target = ledgerAccess.requireLedger(userId, ledgerSlug);
        final var source = ledgerAccess.findLedger(userId, sourceLedgerSlug)
                .orElseThrow(() -> new IllegalArgumentException("Source ledger not found: " + sourceLedgerSlug));
        if (source.id().equals(target.id())) {
            throw new IllegalArgumentException("A ledger cannot copy instruments from itself");
        }

        final Set<String> takenSymbols = instrumentRepository.findAllByLedgerId(target.id()).stream()
                .map(instrument -> instrument.symbol().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());

        final var sourceInstruments = instrumentRepository.findAllByLedgerId(source.id());
        final List<Instrument> created = new ArrayList<>();
        int prices = 0;
        for (var instrument : sourceInstruments) {
            if (!takenSymbols.add(instrument.symbol().toUpperCase(Locale.ROOT))) {
                continue;
            }
            final var copy = instrumentRepository.save(new Instrument(
                    UuidCreator.getTimeOrderedEpoch().toString(),
                    target.id(),
                    instrument.symbol(),
                    instrument.name(),
                    instrument.type(),
                    instrument.currency(),
                    instrument.market(),
                    instrument.isin(),
                    instrument.status(),
                    Instant.now(clock)
            ));
            created.add(copy);

            for (var price : instrumentPriceRepository.findAllByInstrumentId(source.id(), instrument.id())) {
                instrumentPriceRepository.save(new InstrumentPrice(
                        UuidCreator.getTimeOrderedEpoch().toString(),
                        copy.id(),
                        price.price(),
                        price.effectiveDate(),
                        price.source(),
                        Instant.now(clock)
                ));
                prices++;
            }
        }

        log.info("Copied {} instrument(s) with {} price(s) from ledger {} into ledger {} ({} already present)",
                created.size(), prices, source.slug(), target.slug(), sourceInstruments.size() - created.size());
        return created;
    }

    @Override
    @Transactional
    public Instrument update(String userId, String ledgerSlug, String instrumentId, String symbol, String name,
                             InstrumentType type, String currency, String market, String isin, InstrumentStatus status) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        Instrument current = instrumentRepository.findById(ledger.id(), instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));

        // Check if symbol is being changed and would conflict
        if (!current.symbol().equalsIgnoreCase(symbol)) {
            Optional<Instrument> conflict = instrumentRepository.findByLedgerIdAndSymbol(current.ledgerId(), symbol);
            if (conflict.isPresent()) {
                throw new IllegalArgumentException("Instrument with symbol " + symbol + " already exists in this ledger");
            }
        }

        Instrument updated = new Instrument(
            instrumentId,
            current.ledgerId(),
            symbol.toUpperCase(),
            name,
            type,
            currency.toUpperCase(),
            market,
            normalizeIsin(isin),
            status,
            current.createdAt()
        );
        // Only a write that starts fetching a listing counts: editing an
        // instrument keeps its own listing even when the user is over a lowered limit.
        if (!Objects.equals(priceListingOf(updated), priceListingOf(current))) {
            requireWithinListingLimit(userId, updated);
        }

        final var saved = instrumentRepository.update(updated);
        log.info("Updated instrument {} in ledger {}", instrumentId, ledger.slug());
        return saved;
    }

    /**
     * Refuses a write that would make the user's active instruments fetch
     * prices for more distinct ISIN/currency listings than
     * {@code ricash.instrument-prices.listings-per-user}, across all their
     * ledgers. A listing they already fetch elsewhere adds nothing. Not
     * serialized: two concurrent writes may each take the last slot.
     */
    private void requireWithinListingLimit(String userId, Instrument instrument) {
        final var listing = priceListingOf(instrument);
        if (listing == null) {
            return;
        }
        final Set<PriceListing> others = instrumentRepository.findActivePriceListingsOfUser(userId, instrument.id());
        final int limit = priceProviderProperties.listingsPerUser();
        if (!others.contains(listing) && others.size() >= limit) {
            throw new PriceListingLimitException(limit);
        }
    }

    /** The listing the daily refresh fetches for the instrument, or null when it fetches none. */
    private static PriceListing priceListingOf(Instrument instrument) {
        if (instrument.status() != InstrumentStatus.ACTIVE || instrument.isin() == null || instrument.isin().isBlank()) {
            return null;
        }
        return new PriceListing(instrument.isin().strip().toUpperCase(Locale.ROOT),
                instrument.currency().toUpperCase(Locale.ROOT));
    }

    /** Uppercase without surrounding whitespace; blank is no ISIN. The format was checked by {@link Isin}. */
    private static String normalizeIsin(String isin) {
        return isin == null || isin.isBlank() ? null : isin.strip().toUpperCase(Locale.ROOT);
    }

    @Override
    @Transactional
    public void delete(String userId, String ledgerSlug, String instrumentId) {
        final var ledger = ledgerAccess.requireLedger(userId, ledgerSlug);

        instrumentRepository.findById(ledger.id(), instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));

        instrumentRepository.deleteById(ledger.id(), instrumentId);
        log.info("Deleted instrument {} in ledger {}", instrumentId, ledger.slug());
    }
}
