package com.rslima.ricash.ledgers.instruments;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/**
 * Service for managing financial instruments. Every operation takes the
 * caller's userId plus the ledger slug and resolves ownership internally, so
 * an instrument outside the caller's ledger behaves as if it did not exist.
 */
public interface InstrumentService {

    Optional<Instrument> find(String userId, String ledgerSlug, String instrumentId);

    Page<Instrument> listByLedger(String userId, String ledgerSlug, Pageable pageable);

    List<Instrument> listAllByLedger(String userId, String ledgerSlug);

    /**
     * Creates an ACTIVE instrument. The ISIN is stored uppercase, blank as none.
     *
     * @throws PriceListingLimitException when its ISIN and currency would be a
     *         listing beyond the user's {@code listings-per-user}
     */
    Instrument create(String userId, String ledgerSlug, String symbol, String name, InstrumentType type,
                      String currency, String market, String isin);

    /**
     * Replaces an instrument's fields. The ISIN is stored uppercase, blank as none.
     *
     * @throws PriceListingLimitException when the update makes it fetch a listing
     *         it did not (a new ISIN or currency, or reactivation) beyond the
     *         user's {@code listings-per-user}
     */
    Instrument update(String userId, String ledgerSlug, String instrumentId, String symbol, String name,
                      InstrumentType type, String currency, String market, String isin, InstrumentStatus status);

    void delete(String userId, String ledgerSlug, String instrumentId);

    /**
     * Copies another of the user's ledgers' instruments into this one, each
     * with its full price history. An instrument whose symbol already exists
     * here (case-insensitively) is skipped and keeps its own prices.
     *
     * @return the instruments created
     */
    List<Instrument> copyInstruments(String userId, String ledgerSlug, String sourceLedgerSlug);
}
