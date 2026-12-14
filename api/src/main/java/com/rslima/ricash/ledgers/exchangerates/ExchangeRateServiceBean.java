package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.ledgers.MonetaryAmount;
import com.rslima.ricash.ledgers.ProviderItemCounter;
import com.rslima.ricash.ledgers.ProviderItemCounter.Job;
import com.rslima.ricash.ledgers.ProviderItemCounter.Result;
import com.rslima.ricash.ledgers.exchangerates.ExternalExchangeRateService.RateHistory;
import com.rslima.ricash.users.UserRepository;

import com.github.f4b6a3.uuid.UuidCreator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Slf4j
public class ExchangeRateServiceBean implements ExchangeRateService {

    private final ExchangeRateRepository exchangeRateRepository;
    private final UserRepository userRepository;
    private final ExternalExchangeRateService externalExchangeRateService;
    private final Clock clock;
    private final ProviderItemCounter providerItems;
    private final ProviderLookupBudget lookupBudget;

    private static final int RATE_SCALE = 6;
    private static final int AMOUNT_SCALE = 2;

    /**
     * A provider rate this many days older than the date asked for no longer
     * counts as found: the provider is asked again. Long enough for a weekend
     * plus a holiday, which have no bar of their own.
     */
    static final int STALE_AFTER_DAYS = 5;

    /** How far before the date one provider lookup reaches, all of it stored. */
    static final int BACKFILL_DAYS = 365;

    /** The daily refresh covers the pairs that transactions dated within this many days converted. */
    static final int REFRESH_PAIRS_USED_WITHIN_DAYS = 90;

    /** The codes the provider is asked about on a user's behalf; anything else costs quota for nothing. */
    private static final Set<String> ISO_4217_CODES = Currency.getAvailableCurrencies().stream()
        .map(Currency::getCurrencyCode)
        .collect(Collectors.toUnmodifiableSet());

    @Override
    public Optional<BigDecimal> getRate(String userId, String fromCurrency, String toCurrency, LocalDate date) {
        if (fromCurrency.equals(toCurrency)) {
            return Optional.of(BigDecimal.ONE);
        }

        final Optional<StoredRate> stored = latestStoredRate(userId, fromCurrency, toCurrency, date);
        if (stored.isPresent() && !isStale(stored.get(), date)) {
            log.debug("Found a stored rate from {} to {} of {}: {}",
                fromCurrency, toCurrency, stored.get().effectiveDate(), stored.get().rate());
            return Optional.of(stored.get().rate());
        }

        final Optional<BigDecimal> fetched = lookUpProvider(userId, fromCurrency, toCurrency, date);
        if (fetched.isPresent()) {
            return fetched;
        }
        // A rate that stopped being refreshed still beats none: conversions
        // that worked before keep working.
        if (stored.isPresent()) {
            log.info("Using the stored {} -> {} rate of {} for {}: no newer rate available",
                fromCurrency, toCurrency, stored.get().effectiveDate(), date);
            return Optional.of(stored.get().rate());
        }
        log.warn("No exchange rate found for {} to {} on date {} (checked database and external APIs)",
            fromCurrency, toCurrency, date);
        return Optional.empty();
    }

    /** A stored rate as a conversion sees it: already inverted when it was stored the other way. */
    private record StoredRate(BigDecimal rate, LocalDate effectiveDate, boolean manual) {
    }

    /**
     * The latest rate on or before {@code date} the user may use, stored in
     * either direction (the daily refresh keeps one direction per pair): the
     * newer of the two; on the same day, the user's own rate, then the direct
     * one.
     */
    private Optional<StoredRate> latestStoredRate(String userId, String fromCurrency, String toCurrency, LocalDate date) {
        final Optional<StoredRate> direct = exchangeRateRepository.findRate(userId, fromCurrency, toCurrency, date)
            .map(rate -> new StoredRate(rate.rate(), rate.effectiveDate(), rate.isManual()));
        final Optional<StoredRate> inverse = exchangeRateRepository.findRate(userId, toCurrency, fromCurrency, date)
            .map(rate -> new StoredRate(BigDecimal.ONE.divide(rate.rate(), RATE_SCALE, RoundingMode.HALF_UP),
                rate.effectiveDate(), rate.isManual()));
        if (direct.isEmpty() || inverse.isEmpty()) {
            return direct.isPresent() ? direct : inverse;
        }
        final int newer = inverse.get().effectiveDate().compareTo(direct.get().effectiveDate());
        final boolean inverseWins = newer > 0 || (newer == 0 && inverse.get().manual() && !direct.get().manual());
        return inverseWins ? inverse : direct;
    }

    /**
     * A provider rate more than {@link #STALE_AFTER_DAYS} older than the date
     * (or than today, for a later date) belongs to a pair the daily refresh
     * dropped. A manual rate is never stale: its user keeps that pair.
     */
    private boolean isStale(StoredRate stored, LocalDate date) {
        if (stored.manual()) {
            return false;
        }
        final LocalDate today = LocalDate.now(clock);
        final LocalDate reference = date.isAfter(today) ? today : date;
        return stored.effectiveDate().isBefore(reference.minusDays(STALE_AFTER_DAYS));
    }

    /**
     * Asks the provider, whose daily quota every user and the sweeps share,
     * for the rate on {@code date}: only for real currency codes, within the
     * lookup budget. One request brings the pair's last
     * {@link #BACKFILL_DAYS} days up to that date, all stored, so the dates
     * around it (a backlog entered newest first) need no lookup of their own.
     */
    private Optional<BigDecimal> lookUpProvider(String userId, String fromCurrency, String toCurrency, LocalDate date) {
        final String from = fromCurrency.toUpperCase(Locale.ROOT);
        final String to = toCurrency.toUpperCase(Locale.ROOT);
        if (!ISO_4217_CODES.contains(from) || !ISO_4217_CODES.contains(to)) {
            log.info("No usable rate in database for {} to {} on {}, and no provider lookup: not both ISO 4217 codes",
                from, to, date);
            return Optional.empty();
        }
        switch (lookupBudget.tryAcquire(userId)) {
            case USER_LIMIT -> {
                log.info("No usable rate in database for {} to {} on {}, and no provider lookup: "
                    + "the user's daily limit is reached", from, to, date);
                return Optional.empty();
            }
            case TOTAL_LIMIT -> {
                log.warn("No usable rate in database for {} to {} on {}, and no provider lookup: "
                    + "the daily limit for all users is reached", from, to, date);
                return Optional.empty();
            }
            case GRANTED -> log.info("No usable rate in database for {} to {} on {}, fetching from external API",
                from, to, date);
        }

        final RateHistory history =
            externalExchangeRateService.fetchHistory(from, to, date.minusDays(BACKFILL_DAYS), date);
        if (history.isEmpty()) {
            return Optional.empty();
        }
        saveHistory(history);
        return history.rateOn(from, date);
    }

    /** Stores a fetched history as shared provider rates, one per bar, in the ticker's direction. */
    private void saveHistory(RateHistory history) {
        try {
            for (Map.Entry<LocalDate, BigDecimal> close : history.closes().entrySet()) {
                exchangeRateRepository.saveExternal(
                    newRate(history.fromCurrency(), history.toCurrency(), close.getValue(), close.getKey()));
            }
            log.info("Saved {} external rate(s) {} -> {} from {} to {}", history.closes().size(),
                history.fromCurrency(), history.toCurrency(),
                history.closes().firstKey(), history.closes().lastKey());
        } catch (RuntimeException e) {
            // The conversion still has its rate, even if storing failed.
            log.warn("Failed to save external rates {} -> {} to database: {}",
                history.fromCurrency(), history.toCurrency(), e.getMessage());
        }
    }

    @Override
    public Optional<MonetaryAmount> convert(String userId, MonetaryAmount amount, String toCurrency, LocalDate date) {
        if (amount.currency().equals(toCurrency)) {
            return Optional.of(amount);
        }

        Optional<BigDecimal> rate = getRate(userId, amount.currency(), toCurrency, date);
        if (rate.isEmpty()) {
            log.warn("Cannot convert {} to {} on {}: no rate available", amount.currency(), toCurrency, date);
            return Optional.empty();
        }

        BigDecimal convertedAmount = amount.amount().multiply(rate.get())
            .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);

        log.debug("Converted {} to {} at rate {}", amount.currency(), toCurrency, rate.get());

        return Optional.of(new MonetaryAmount(convertedAmount, toCurrency));
    }

    /**
     * Validates and normalizes a rate to store. The repository's save method
     * decides its source and owner.
     */
    private ExchangeRate newRate(String fromCurrency, String toCurrency, BigDecimal rate, LocalDate effectiveDate) {
        final String from = fromCurrency.toUpperCase(Locale.ROOT);
        final String to = toCurrency.toUpperCase(Locale.ROOT);
        if (from.equals(to)) {
            throw new IllegalArgumentException("Cannot create exchange rate for same currency: " + from);
        }

        if (rate.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Exchange rate must be positive: " + rate);
        }

        return new ExchangeRate(
            UuidCreator.getTimeOrderedEpoch().toString(),
            from,
            to,
            rate.setScale(RATE_SCALE, RoundingMode.HALF_UP),
            effectiveDate,
            null,
            Instant.now(clock)
        );
    }

    @Override
    @Transactional
    public Optional<ExchangeRate> refreshRate(String fromCurrency, String toCurrency, LocalDate date) {
        String from = fromCurrency.toUpperCase();
        String to = toCurrency.toUpperCase();

        if (from.equals(to)) {
            throw new IllegalArgumentException("Cannot fetch exchange rate for same currency: " + from);
        }

        // Force-fetch from the external provider, bypassing the database cache.
        log.info("Force-refreshing external rate {} -> {} on {}", from, to, date);
        Optional<BigDecimal> externalRate = externalExchangeRateService.fetchRate(from, to, date);

        if (externalRate.isEmpty()) {
            log.warn("External provider returned no rate for {} -> {} on {}", from, to, date);
            return Optional.empty();
        }

        // Upserts the provider rate for that day; users' manual rates for the
        // same day are separate rows and keep winning in their own lookups.
        ExchangeRate saved = exchangeRateRepository.saveExternal(newRate(from, to, externalRate.get(), date));
        log.info("Saved refreshed external rate {} -> {} = {} on {}", from, to, saved.rate(), date);
        return Optional.of(saved);
    }

    // Deliberately NOT @Transactional: the sweep performs one external HTTP
    // call per pair and must not hold a pooled DB connection while doing so.
    // Each upsert is a single atomic statement and the operation is
    // idempotent, so an interrupted sweep simply completes on the next run.
    @Override
    public int refreshAllKnownRates() {
        final LocalDate today = LocalDate.now(clock);
        final LocalDate yesterday = today.minusDays(1);
        List<CurrencyPair> pairs =
            exchangeRateRepository.findPairsToRefresh(today.minusDays(REFRESH_PAIRS_USED_WITHIN_DAYS));
        log.info("Refreshing exchange rates for {} currency pair(s) in use", pairs.size());

        int refreshed = 0;
        for (CurrencyPair pair : pairs) {
            try {
                // One request covers both days, or two when only the inverse
                // ticker answers, whose direction is stored and so refreshed
                // from then on. EODHD dates bars by UTC day, so today's is
                // still moving when the sweep runs (21:00 UTC); yesterday's
                // has closed since, and replaces the value the previous run
                // stored.
                final RateHistory history =
                    externalExchangeRateService.fetchHistory(pair.fromCurrency(), pair.toCurrency(), yesterday, today);
                final String from = history.fromCurrency();
                final String to = history.toCurrency();
                final Optional<BigDecimal> settled = history.rateOn(from, yesterday);
                if (settled.isPresent()) {
                    exchangeRateRepository.saveExternal(newRate(from, to, settled.get(), yesterday));
                }
                final Optional<BigDecimal> current = history.rateOn(from, today);
                if (current.isEmpty()) {
                    log.warn("External provider returned no rate for {} -> {} on {}", from, to, today);
                    providerItems.count(Job.EXCHANGE_RATE_REFRESH, Result.UNAVAILABLE);
                    continue;
                }
                ExchangeRate saved = exchangeRateRepository.saveExternal(newRate(from, to, current.get(), today));
                log.info("Refreshed external rate {} -> {} = {} on {}{}", from, to, saved.rate(), today,
                    settled.map(rate -> " (" + yesterday + " settled at " + rate + ")").orElse(""));
                refreshed++;
                providerItems.count(Job.EXCHANGE_RATE_REFRESH, Result.REFRESHED);
            } catch (RuntimeException e) {
                log.warn("Failed to refresh rate {} -> {}: {}",
                    pair.fromCurrency(), pair.toCurrency(), e.getMessage());
                providerItems.count(Job.EXCHANGE_RATE_REFRESH, Result.FAILED);
            }
        }
        return refreshed;
    }

    // Deliberately NOT @Transactional, like the daily sweep: one external HTTP
    // call per pair. Each update is a single guarded statement and re-running
    // the whole re-fetch is idempotent.
    @Override
    public StoredRatesRefetch refetchStoredRates() {
        Map<CurrencyPair, List<ExchangeRate>> byPair = new LinkedHashMap<>();
        for (ExchangeRate stored : exchangeRateRepository.findAllExternal()) {
            byPair.computeIfAbsent(new CurrencyPair(stored.fromCurrency(), stored.toCurrency()),
                pair -> new ArrayList<>()).add(stored);
        }

        int changed = 0;
        int unchanged = 0;
        int unavailable = 0;
        for (Map.Entry<CurrencyPair, List<ExchangeRate>> entry : byPair.entrySet()) {
            final CurrencyPair pair = entry.getKey();
            final List<ExchangeRate> stored = entry.getValue();

            Map<LocalDate, BigDecimal> fresh;
            try {
                fresh = externalExchangeRateService.fetchRates(pair.fromCurrency(), pair.toCurrency(),
                    stored.stream().map(ExchangeRate::effectiveDate).toList());
            } catch (RuntimeException e) {
                log.warn("Failed to re-fetch rates {} -> {}: {}", pair.fromCurrency(), pair.toCurrency(), e.getMessage());
                unavailable += stored.size();
                continue;
            }

            for (ExchangeRate rate : stored) {
                BigDecimal value = fresh.get(rate.effectiveDate());
                if (value == null) {
                    unavailable++;
                } else if (value.compareTo(rate.rate()) == 0) {
                    unchanged++;
                } else if (exchangeRateRepository.updateExternalRate(rate.id(),
                        value.setScale(RATE_SCALE, RoundingMode.HALF_UP)) == 1) {
                    changed++;
                } else {
                    // Deleted since it was read.
                    unchanged++;
                }
            }
        }

        log.info("Re-fetched stored exchange rates for {} pair(s): {} changed, {} unchanged, {} unavailable",
            byPair.size(), changed, unchanged, unavailable);
        providerItems.count(Job.EXCHANGE_RATE_REFETCH, Result.CHANGED, changed);
        providerItems.count(Job.EXCHANGE_RATE_REFETCH, Result.UNCHANGED, unchanged);
        providerItems.count(Job.EXCHANGE_RATE_REFETCH, Result.UNAVAILABLE, unavailable);
        return new StoredRatesRefetch(byPair.size(), changed, unchanged, unavailable);
    }

    @Override
    @Transactional
    public ExchangeRate saveManualRate(String userId, String fromCurrency, String toCurrency, BigDecimal rate,
                                       LocalDate effectiveDate) {
        final var exchangeRate = newRate(fromCurrency, toCurrency, rate, effectiveDate);
        // A manual rate is owned through users(id); a user who has not created
        // a ledger yet has no row there.
        userRepository.createIfAbsent(userId);
        final var saved = exchangeRateRepository.saveManual(userId, exchangeRate);
        log.info("Saved manual exchange rate {} {} -> {} = {} on {}",
            saved.id(), saved.fromCurrency(), saved.toCurrency(), saved.rate(), saved.effectiveDate());
        return saved;
    }

    @Override
    @Transactional
    public ManualRatesTransfer transferManualRates(String fromUserId, String toUserId) {
        final int dropped = exchangeRateRepository.deleteManualRatesShadowedBy(fromUserId, toUserId);
        final int moved = exchangeRateRepository.transferManualRates(fromUserId, toUserId);
        log.info("Moved {} manual exchange rate(s) to another user; dropped {} that user already had", moved, dropped);
        return new ManualRatesTransfer(moved, dropped);
    }

    @Override
    public List<CurrencyPair> listPairs(String userId) {
        return exchangeRateRepository.findDistinctPairs(userId);
    }

    @Override
    public List<ExchangeRate> history(String userId, String fromCurrency, String toCurrency, LocalDate since) {
        return exchangeRateRepository.findHistory(userId,
            fromCurrency.toUpperCase(Locale.ROOT), toCurrency.toUpperCase(Locale.ROOT), since);
    }

    @Override
    public Page<ExchangeRate> listRates(String userId, Pageable pageable) {
        return exchangeRateRepository.findAll(userId, pageable);
    }

    @Override
    @Transactional
    public void deleteRate(String userId, boolean admin, String id) {
        final var rate = exchangeRateRepository.findVisibleById(userId, id)
            .orElseThrow(() -> new ExchangeRateNotFoundException(id));
        // Provider rates are shared by every user: only an admin removes one.
        if (!rate.isManual() && !admin) {
            throw new AccessDeniedException("Only an admin may delete a provider exchange rate");
        }
        exchangeRateRepository.deleteById(userId, id);
        log.info("Deleted {} exchange rate {}", rate.source(), id);
    }
}
