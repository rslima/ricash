package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.ledgers.MonetaryAmount;
import com.rslima.ricash.ledgers.ProviderItemCounter;
import com.rslima.ricash.ledgers.ProviderItemCounter.Job;
import com.rslima.ricash.ledgers.ProviderItemCounter.Result;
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

    /** The codes the provider is asked about on a user's behalf; anything else costs quota for nothing. */
    private static final Set<String> ISO_4217_CODES = Currency.getAvailableCurrencies().stream()
        .map(Currency::getCurrencyCode)
        .collect(Collectors.toUnmodifiableSet());

    @Override
    public Optional<BigDecimal> getRate(String userId, String fromCurrency, String toCurrency, LocalDate date) {
        if (fromCurrency.equals(toCurrency)) {
            return Optional.of(BigDecimal.ONE);
        }

        // Try to find direct rate (fromCurrency -> toCurrency) in database
        Optional<ExchangeRate> directRate = exchangeRateRepository.findRate(userId, fromCurrency, toCurrency, date);
        if (directRate.isPresent()) {
            log.debug("Found direct rate in database from {} to {}: {}", fromCurrency, toCurrency, directRate.get().rate());
            return Optional.of(directRate.get().rate());
        }

        // Try to find inverse rate (toCurrency -> fromCurrency) in database and calculate inverse
        Optional<ExchangeRate> inverseRate = exchangeRateRepository.findRate(userId, toCurrency, fromCurrency, date);
        if (inverseRate.isPresent()) {
            BigDecimal calculatedRate = BigDecimal.ONE.divide(inverseRate.get().rate(), RATE_SCALE, RoundingMode.HALF_UP);
            log.debug("Found inverse rate in database from {} to {} ({}), calculated as: {}",
                toCurrency, fromCurrency, inverseRate.get().rate(), calculatedRate);
            return Optional.of(calculatedRate);
        }

        // No rate in database - ask the provider, whose daily quota every user
        // and the sweeps share: only for real currency codes, within the budget.
        if (!ISO_4217_CODES.contains(fromCurrency.toUpperCase(Locale.ROOT))
                || !ISO_4217_CODES.contains(toCurrency.toUpperCase(Locale.ROOT))) {
            log.info("No rate in database for {} to {} on {}, and no provider lookup: not both ISO 4217 codes",
                fromCurrency, toCurrency, date);
            return Optional.empty();
        }
        switch (lookupBudget.tryAcquire(userId)) {
            case USER_LIMIT -> {
                log.info("No rate in database for {} to {} on {}, and no provider lookup: the user's daily limit is reached",
                    fromCurrency, toCurrency, date);
                return Optional.empty();
            }
            case TOTAL_LIMIT -> {
                log.warn("No rate in database for {} to {} on {}, and no provider lookup: the daily limit for all users is reached",
                    fromCurrency, toCurrency, date);
                return Optional.empty();
            }
            case GRANTED -> log.info("No rate in database for {} to {} on {}, fetching from external API",
                fromCurrency, toCurrency, date);
        }
        Optional<BigDecimal> externalRate = externalExchangeRateService.fetchRate(fromCurrency, toCurrency, date);

        if (externalRate.isPresent()) {
            // Save the fetched rate as a shared provider rate for future use
            try {
                exchangeRateRepository.saveExternal(newRate(fromCurrency, toCurrency, externalRate.get(), date));
                log.info("Saved external rate to database: {} -> {} = {}",
                    fromCurrency, toCurrency, externalRate.get());
            } catch (Exception e) {
                log.warn("Failed to save external rate to database: {}", e.getMessage());
                // Continue anyway - we have the rate even if we couldn't save it
            }
            return externalRate;
        }

        log.warn("No exchange rate found for {} to {} on date {} (checked database and external APIs)",
            fromCurrency, toCurrency, date);
        return Optional.empty();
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
        List<CurrencyPair> pairs = exchangeRateRepository.findDistinctExternalPairs();
        log.info("Refreshing exchange rates for {} known currency pair(s)", pairs.size());

        int refreshed = 0;
        for (CurrencyPair pair : pairs) {
            final String from = pair.fromCurrency();
            final String to = pair.toCurrency();
            try {
                // One request covers both days. EODHD dates bars by UTC day, so
                // today's is still moving when the sweep runs (21:00 UTC);
                // yesterday's has closed since, and replaces the value the
                // previous run stored.
                Map<LocalDate, BigDecimal> rates =
                    externalExchangeRateService.fetchRates(from, to, List.of(yesterday, today));
                BigDecimal settled = rates.get(yesterday);
                if (settled != null) {
                    exchangeRateRepository.saveExternal(newRate(from, to, settled, yesterday));
                }
                BigDecimal current = rates.get(today);
                if (current == null) {
                    log.warn("External provider returned no rate for {} -> {} on {}", from, to, today);
                    providerItems.count(Job.EXCHANGE_RATE_REFRESH, Result.UNAVAILABLE);
                    continue;
                }
                ExchangeRate saved = exchangeRateRepository.saveExternal(newRate(from, to, current, today));
                log.info("Refreshed external rate {} -> {} = {} on {}{}", from, to, saved.rate(), today,
                    settled == null ? "" : " (" + yesterday + " settled at " + settled + ")");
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
