package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.ledgers.exchangerates.ExternalExchangeRateService.RateHistory;
import com.rslima.ricash.ledgers.MonetaryAmount;
import com.rslima.ricash.ledgers.ProviderItemCounter;
import com.rslima.ricash.users.UserRepository;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExchangeRateServiceBeanTest {

    @Mock
    private ExchangeRateRepository exchangeRateRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ExternalExchangeRateService externalExchangeRateService;

    private ExchangeRateServiceBean exchangeRateService;

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    private static final LocalDate DATE = LocalDate.of(2026, 1, 15);
    private static final String USER = "user-1";

    /**
     * Frozen clock: "today" for the scheduled sweep is 2026-09-16 — a date
     * deliberately distinct from any plausible test-run date, so a regression
     * to LocalDate.now() cannot silently pass.
     */
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 16);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    /** The daily refresh covers the pairs that transactions dated since then converted. */
    private static final LocalDate USED_SINCE = TODAY.minusDays(ExchangeRateServiceBean.REFRESH_PAIRS_USED_WITHIN_DAYS);
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-09-16T12:00:00Z"), ZoneOffset.UTC);

    /** Provider lookups a user's conversions may trigger per day, and all users' together, in these tests. */
    private static final int USER_LOOKUPS_PER_DAY = 2;
    private static final int LOOKUPS_PER_DAY = 3;

    @BeforeEach
    void setUp() {
        exchangeRateService = new ExchangeRateServiceBean(exchangeRateRepository, userRepository, externalExchangeRateService,
                FIXED_CLOCK, new ProviderItemCounter(meterRegistry),
                new ProviderLookupBudget(FIXED_CLOCK, USER_LOOKUPS_PER_DAY, LOOKUPS_PER_DAY));
    }

    /** What the sweep counted under {@code ricash.provider.items} for one job and result. */
    private double items(String job, String result) {
        var counter = meterRegistry.find(ProviderItemCounter.METRIC).tags(ProviderItemCounter.SWEEP_TAG, job, ProviderItemCounter.RESULT_TAG, result).counter();
        return counter == null ? 0 : counter.count();
    }

    /** The repository's upserts return the stored row, whose source the SQL sets. */
    private static ExchangeRate storedAs(ExchangeRate rate, String source) {
        return new ExchangeRate(rate.id(), rate.fromCurrency(), rate.toCurrency(), rate.rate(),
                rate.effectiveDate(), source, rate.createdAt());
    }

    private void stubSaveExternal() {
        when(exchangeRateRepository.saveExternal(any()))
                .thenAnswer(invocation -> storedAs(invocation.getArgument(0), ExchangeRate.EXTERNAL_API));
    }

    /** Closes by bar date, in the direction of the ticker that answered: "2026-01-15", "5.50", ... */
    private static RateHistory history(String from, String to, String... datesAndCloses) {
        var closes = new TreeMap<LocalDate, BigDecimal>();
        for (int i = 0; i < datesAndCloses.length; i += 2) {
            closes.put(LocalDate.parse(datesAndCloses[i]), new BigDecimal(datesAndCloses[i + 1]));
        }
        return new RateHistory(from, to, closes);
    }

    private static ExchangeRate stored(String from, String to, String rate, LocalDate date, String source) {
        return new ExchangeRate("r-" + from + to + date, from, to, new BigDecimal(rate), date, source, Instant.EPOCH);
    }

    private void stubStored(String from, String to, ExchangeRate rate) {
        when(exchangeRateRepository.findRate(USER, from, to, DATE)).thenReturn(Optional.ofNullable(rate));
    }

    /** The provider lookup a conversion on {@code date} makes: the pair's last year up to that date. */
    private RateHistory lookUp(String from, String to, LocalDate date) {
        return externalExchangeRateService.fetchHistory(from, to, date.minusDays(ExchangeRateServiceBean.BACKFILL_DAYS), date);
    }

    // --- chart tests ---

    @Test
    void listPairs_delegatesToRepository() {
        var pairs = List.of(new CurrencyPair("GBP", "BRL"), new CurrencyPair("USD", "BRL"));
        when(exchangeRateRepository.findDistinctPairs(USER)).thenReturn(pairs);

        assertThat(exchangeRateService.listPairs(USER)).isEqualTo(pairs);
    }

    @Test
    void history_uppercasesThePair() {
        var since = LocalDate.of(2026, 1, 1);
        var rate = new ExchangeRate("id", "USD", "BRL", new BigDecimal("5.70"), DATE, "EXTERNAL_API", Instant.now());
        when(exchangeRateRepository.findHistory(USER, "USD", "BRL", since)).thenReturn(List.of(rate));

        assertThat(exchangeRateService.history(USER, "usd", "brl", since)).containsExactly(rate);
    }

    @Test
    void listRates_listsWhatTheUserSees() {
        var pageable = PageRequest.of(0, 20);
        var page = new PageImpl<>(List.<ExchangeRate>of(), pageable, 0);
        when(exchangeRateRepository.findAll(USER, pageable)).thenReturn(page);

        assertThat(exchangeRateService.listRates(USER, pageable)).isSameAs(page);
    }

    // --- getRate tests ---

    @Test
    void getRate_sameCurrency_returnsOne() {
        var result = exchangeRateService.getRate(USER, "USD", "USD", DATE);

        assertThat(result).contains(BigDecimal.ONE);
        verifyNoInteractions(exchangeRateRepository);
    }

    @Test
    void getRate_directRate_returnsRate() {
        var rate = new ExchangeRate("id", "USD", "BRL", new BigDecimal("5.50"), DATE, "MANUAL", Instant.now());
        when(exchangeRateRepository.findRate(USER, "USD", "BRL", DATE)).thenReturn(Optional.of(rate));
        when(exchangeRateRepository.findRate(USER, "BRL", "USD", DATE)).thenReturn(Optional.empty());

        var result = exchangeRateService.getRate(USER, "USD", "BRL", DATE);

        assertThat(result).contains(new BigDecimal("5.50"));
    }

    @Test
    void getRate_inverseRate_returnsCalculatedInverse() {
        var rate = new ExchangeRate("id", "BRL", "USD", new BigDecimal("5.00"), DATE, "MANUAL", Instant.now());
        when(exchangeRateRepository.findRate(USER, "USD", "BRL", DATE)).thenReturn(Optional.empty());
        when(exchangeRateRepository.findRate(USER, "BRL", "USD", DATE)).thenReturn(Optional.of(rate));

        var result = exchangeRateService.getRate(USER, "USD", "BRL", DATE);

        assertThat(result).isPresent();
        assertThat(result.get()).isEqualByComparingTo(BigDecimal.ONE.divide(new BigDecimal("5.00"), 6, RoundingMode.HALF_UP));
    }

    @Test
    void getRate_externalFallback_fetchesTheYearUpToTheDateAndSavesEveryBar() {
        stubStored("USD", "BRL", null);
        stubStored("BRL", "USD", null);
        when(lookUp("USD", "BRL", DATE)).thenReturn(history("USD", "BRL",
                "2025-03-03", "5.10", "2026-01-14", "5.40", "2026-01-15", "5.50"));
        stubSaveExternal();

        var result = exchangeRateService.getRate(USER, "USD", "BRL", DATE);

        assertThat(result).contains(new BigDecimal("5.500000"));
        // Stored as shared provider data, never as the user's own rate, so
        // the dates before it (a backlog entered newest first) need no lookup.
        var captor = ArgumentCaptor.forClass(ExchangeRate.class);
        verify(exchangeRateRepository, times(3)).saveExternal(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(r -> r.fromCurrency() + "->" + r.toCurrency() + " " + r.effectiveDate() + " " + r.rate())
                .containsExactly(
                        "USD->BRL 2025-03-03 5.100000",
                        "USD->BRL 2026-01-14 5.400000",
                        "USD->BRL 2026-01-15 5.500000");
        verify(exchangeRateRepository, never()).saveManual(any(), any());
    }

    @Test
    void getRate_historyFromTheInverseTicker_isStoredItsWayAndInverted() {
        stubStored("BRL", "USD", null);
        stubStored("USD", "BRL", null);
        when(lookUp("BRL", "USD", DATE)).thenReturn(history("USD", "BRL", "2026-01-15", "5.00"));
        stubSaveExternal();

        assertThat(exchangeRateService.getRate(USER, "BRL", "USD", DATE)).contains(new BigDecimal("0.200000"));

        var captor = ArgumentCaptor.forClass(ExchangeRate.class);
        verify(exchangeRateRepository).saveExternal(captor.capture());
        assertThat(captor.getValue().fromCurrency()).isEqualTo("USD");
        assertThat(captor.getValue().rate()).isEqualByComparingTo("5.00");
    }

    @Test
    void getRate_externalFails_returnsEmpty() {
        stubStored("USD", "BRL", null);
        stubStored("BRL", "USD", null);
        when(lookUp("USD", "BRL", DATE)).thenReturn(RateHistory.empty("USD", "BRL"));

        var result = exchangeRateService.getRate(USER, "USD", "BRL", DATE);

        assertThat(result).isEmpty();
        verify(exchangeRateRepository, never()).saveExternal(any());
    }

    @Test
    void getRate_aNewerInverseRate_beatsAnOlderDirectOne() {
        // The daily refresh keeps one direction per pair: the other one's
        // last rate is history, not today's rate.
        stubStored("USD", "BRL", stored("USD", "BRL", "5.00", DATE.minusDays(3), "EXTERNAL_API"));
        stubStored("BRL", "USD", stored("BRL", "USD", "0.25", DATE.minusDays(1), "EXTERNAL_API"));

        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE)).contains(new BigDecimal("4.000000"));
    }

    @Test
    void getRate_sameDayInBothDirections_prefersTheUsersOwnRateThenTheDirectOne() {
        stubStored("USD", "BRL", stored("USD", "BRL", "5.00", DATE, "EXTERNAL_API"));
        stubStored("BRL", "USD", stored("BRL", "USD", "0.25", DATE, "MANUAL"));
        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE)).contains(new BigDecimal("4.000000"));

        stubStored("BRL", "USD", stored("BRL", "USD", "0.25", DATE, "EXTERNAL_API"));
        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE)).contains(new BigDecimal("5.00"));
    }

    @Test
    void getRate_aStaleProviderRate_asksTheProviderAgain() {
        // The pair left the daily refresh: its last rate is too old to use as is.
        stubStored("USD", "BRL", stored("USD", "BRL", "5.00",
                DATE.minusDays(ExchangeRateServiceBean.STALE_AFTER_DAYS + 1), "EXTERNAL_API"));
        stubStored("BRL", "USD", null);
        when(lookUp("USD", "BRL", DATE)).thenReturn(history("USD", "BRL", "2026-01-15", "5.60"));
        stubSaveExternal();

        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE)).contains(new BigDecimal("5.600000"));
    }

    @Test
    void getRate_aStaleProviderRate_isStillUsedWhenTheProviderHasNothingNewer() {
        stubStored("USD", "BRL", stored("USD", "BRL", "5.00", DATE.minusDays(30), "EXTERNAL_API"));
        stubStored("BRL", "USD", null);
        when(lookUp("USD", "BRL", DATE)).thenReturn(RateHistory.empty("USD", "BRL"));

        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE)).contains(new BigDecimal("5.00"));
    }

    @Test
    void getRate_aRecentProviderRate_isNotStale() {
        stubStored("USD", "BRL", stored("USD", "BRL", "5.00",
                DATE.minusDays(ExchangeRateServiceBean.STALE_AFTER_DAYS), "EXTERNAL_API"));
        stubStored("BRL", "USD", null);

        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE)).contains(new BigDecimal("5.00"));
        verifyNoInteractions(externalExchangeRateService);
    }

    @Test
    void getRate_anOldManualRate_isNeverStale() {
        // The user keeps that pair by hand.
        stubStored("USD", "BRL", stored("USD", "BRL", "5.00", DATE.minusDays(400), "MANUAL"));
        stubStored("BRL", "USD", null);

        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE)).contains(new BigDecimal("5.00"));
        verifyNoInteractions(externalExchangeRateService);
    }

    @Test
    void getRate_aFutureDate_judgesStalenessAgainstToday() {
        LocalDate nextMonth = TODAY.plusDays(30);
        when(exchangeRateRepository.findRate(USER, "USD", "BRL", nextMonth))
                .thenReturn(Optional.of(stored("USD", "BRL", "5.00", YESTERDAY, "EXTERNAL_API")));
        when(exchangeRateRepository.findRate(USER, "BRL", "USD", nextMonth)).thenReturn(Optional.empty());

        assertThat(exchangeRateService.getRate(USER, "USD", "BRL", nextMonth)).contains(new BigDecimal("5.00"));
        verifyNoInteractions(externalExchangeRateService);
    }

    @Test
    void getRate_notAnIsoCurrencyCode_neverAsksTheProvider() {
        when(exchangeRateRepository.findRate(eq(USER), any(), any(), eq(DATE))).thenReturn(Optional.empty());

        assertThat(exchangeRateService.getRate(USER, "QQQ", "BRL", DATE)).isEmpty();
        assertThat(exchangeRateService.getRate(USER, "BRL", "QQQ", DATE)).isEmpty();

        verifyNoInteractions(externalExchangeRateService);
    }

    @Test
    void getRate_notAnIsoCurrencyCode_stillUsesAStoredRate() {
        // A user's manual rate for a made-up code keeps working; only the provider is off limits.
        when(exchangeRateRepository.findRate(USER, "QQQ", "BRL", DATE))
                .thenReturn(Optional.of(new ExchangeRate("r1", "QQQ", "BRL", new BigDecimal("2.000000"), DATE, "MANUAL", Instant.EPOCH)));
        when(exchangeRateRepository.findRate(USER, "BRL", "QQQ", DATE)).thenReturn(Optional.empty());

        assertThat(exchangeRateService.getRate(USER, "QQQ", "BRL", DATE)).contains(new BigDecimal("2.000000"));
        verifyNoInteractions(externalExchangeRateService);
    }

    @Test
    void getRate_afterTheUsersDailyLimit_stopsAskingTheProvider() {
        when(exchangeRateRepository.findRate(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(externalExchangeRateService.fetchHistory(any(), any(), any(), any())).thenReturn(RateHistory.empty("USD", "BRL"));

        for (int i = 0; i < USER_LOOKUPS_PER_DAY + 3; i++) {
            assertThat(exchangeRateService.getRate(USER, "USD", "BRL", DATE.minusDays(i))).isEmpty();
        }
        verify(externalExchangeRateService, times(USER_LOOKUPS_PER_DAY)).fetchHistory(any(), any(), any(), any());

        // Another user still has their own lookups.
        exchangeRateService.getRate("user-2", "USD", "BRL", DATE);
        verify(externalExchangeRateService, times(USER_LOOKUPS_PER_DAY + 1)).fetchHistory(any(), any(), any(), any());
    }

    @Test
    void getRate_afterTheDailyLimitForAllUsers_stopsAskingTheProvider() {
        when(exchangeRateRepository.findRate(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(externalExchangeRateService.fetchHistory(any(), any(), any(), any())).thenReturn(RateHistory.empty("USD", "BRL"));

        for (int i = 0; i < LOOKUPS_PER_DAY + 2; i++) {
            exchangeRateService.getRate("user-" + i, "USD", "BRL", DATE);
        }

        verify(externalExchangeRateService, times(LOOKUPS_PER_DAY)).fetchHistory(any(), any(), any(), any());
    }

    @Test
    void getRate_storedRates_spendNoLookups() {
        when(exchangeRateRepository.findRate(USER, "USD", "BRL", DATE))
                .thenReturn(Optional.of(new ExchangeRate("r1", "USD", "BRL", new BigDecimal("5.000000"), DATE, "EXTERNAL_API", Instant.EPOCH)));
        when(exchangeRateRepository.findRate(USER, "BRL", "USD", DATE)).thenReturn(Optional.empty());
        for (int i = 0; i < 10; i++) {
            exchangeRateService.getRate(USER, "USD", "BRL", DATE);
        }

        when(exchangeRateRepository.findRate(USER, "EUR", "BRL", DATE)).thenReturn(Optional.empty());
        when(exchangeRateRepository.findRate(USER, "BRL", "EUR", DATE)).thenReturn(Optional.empty());
        when(lookUp("EUR", "BRL", DATE)).thenReturn(RateHistory.empty("EUR", "BRL"));
        exchangeRateService.getRate(USER, "EUR", "BRL", DATE);

        verify(externalExchangeRateService, times(1)).fetchHistory(any(), any(), any(), any());
    }

    @Test
    void refreshRate_isNotLimitedByTheUsersBudget() {
        // The admin fetch spends quota deliberately; the users' budget does not apply to it.
        when(exchangeRateRepository.findRate(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(externalExchangeRateService.fetchHistory(any(), any(), any(), any())).thenReturn(RateHistory.empty("USD", "BRL"));
        when(externalExchangeRateService.fetchRate(any(), any(), any())).thenReturn(Optional.empty());
        for (int i = 0; i < LOOKUPS_PER_DAY; i++) {
            exchangeRateService.getRate("user-" + i, "USD", "BRL", DATE);
        }

        exchangeRateService.refreshRate("USD", "BRL", DATE);

        verify(externalExchangeRateService).fetchRate("USD", "BRL", DATE);
    }

    // --- convert tests ---

    @Test
    void convert_sameCurrency_returnsSameAmount() {
        var amount = new MonetaryAmount(BigDecimal.TEN, "USD");

        var result = exchangeRateService.convert(USER, amount, "USD", DATE);

        assertThat(result).contains(amount);
    }

    @Test
    void convert_rateAvailable_convertsAmount() {
        var amount = new MonetaryAmount(new BigDecimal("100.00"), "USD");
        var rate = new ExchangeRate("id", "USD", "BRL", new BigDecimal("5.50"), DATE, "MANUAL", Instant.now());
        when(exchangeRateRepository.findRate(USER, "USD", "BRL", DATE)).thenReturn(Optional.of(rate));

        var result = exchangeRateService.convert(USER, amount, "BRL", DATE);

        assertThat(result).isPresent();
        assertThat(result.get().amount()).isEqualByComparingTo(new BigDecimal("550.00"));
        assertThat(result.get().currency()).isEqualTo("BRL");
    }

    @Test
    void convert_noRateAvailable_returnsEmpty() {
        var amount = new MonetaryAmount(BigDecimal.TEN, "USD");
        when(exchangeRateRepository.findRate(USER, "USD", "BRL", DATE)).thenReturn(Optional.empty());
        when(exchangeRateRepository.findRate(USER, "BRL", "USD", DATE)).thenReturn(Optional.empty());
        when(lookUp("USD", "BRL", DATE)).thenReturn(RateHistory.empty("USD", "BRL"));

        var result = exchangeRateService.convert(USER, amount, "BRL", DATE);

        assertThat(result).isEmpty();
    }

    // --- saveManualRate tests ---

    @Test
    void saveManualRate_savesTheUsersOwnRate() {
        when(exchangeRateRepository.saveManual(eq(USER), any()))
                .thenAnswer(invocation -> storedAs(invocation.getArgument(1), ExchangeRate.MANUAL));

        var result = exchangeRateService.saveManualRate(USER, "usd", "brl", new BigDecimal("5.50"), DATE);

        assertThat(result.fromCurrency()).isEqualTo("USD");
        assertThat(result.toCurrency()).isEqualTo("BRL");
        assertThat(result.rate()).isEqualByComparingTo(new BigDecimal("5.500000"));
        assertThat(result.source()).isEqualTo(ExchangeRate.MANUAL);

        var captor = ArgumentCaptor.forClass(ExchangeRate.class);
        // The user row comes first: a manual rate is owned through users(id).
        var inOrder = inOrder(userRepository, exchangeRateRepository);
        inOrder.verify(userRepository).createIfAbsent(USER);
        inOrder.verify(exchangeRateRepository).saveManual(eq(USER), captor.capture());
        assertThat(captor.getValue().id()).isNotNull();
        assertThat(captor.getValue().rate().scale()).isEqualTo(6);
        verify(exchangeRateRepository, never()).saveExternal(any());
    }

    @Test
    void saveManualRate_sameCurrency_throws() {
        assertThatThrownBy(() -> exchangeRateService.saveManualRate(USER, "USD", "usd", BigDecimal.ONE, DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("same currency");
        verifyNoInteractions(exchangeRateRepository, userRepository);
    }

    @Test
    void saveManualRate_zeroRate_throws() {
        assertThatThrownBy(() -> exchangeRateService.saveManualRate(USER, "USD", "BRL", BigDecimal.ZERO, DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }

    @Test
    void saveManualRate_negativeRate_throws() {
        assertThatThrownBy(() -> exchangeRateService.saveManualRate(USER, "USD", "BRL", new BigDecimal("-1.5"), DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }

    // --- deleteRate tests ---

    private static ExchangeRate rateWithSource(String id, String source) {
        return new ExchangeRate(id, "USD", "BRL", new BigDecimal("5.50"), DATE, source, Instant.now());
    }

    @Test
    void deleteRate_ownManualRate_isDeleted() {
        when(exchangeRateRepository.findVisibleById(USER, "mine"))
                .thenReturn(Optional.of(rateWithSource("mine", ExchangeRate.MANUAL)));

        exchangeRateService.deleteRate(USER, false, "mine");

        verify(exchangeRateRepository).deleteById(USER, "mine");
    }

    @Test
    void deleteRate_rateTheUserDoesNotSee_isNotFound() {
        when(exchangeRateRepository.findVisibleById(USER, "theirs")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> exchangeRateService.deleteRate(USER, true, "theirs"))
                .isInstanceOf(ExchangeRateNotFoundException.class);
        verify(exchangeRateRepository, never()).deleteById(any(), any());
    }

    @Test
    void deleteRate_providerRate_isForbiddenWithoutTheAdminRole() {
        when(exchangeRateRepository.findVisibleById(USER, "shared"))
                .thenReturn(Optional.of(rateWithSource("shared", ExchangeRate.EXTERNAL_API)));

        assertThatThrownBy(() -> exchangeRateService.deleteRate(USER, false, "shared"))
                .isInstanceOf(AccessDeniedException.class);
        verify(exchangeRateRepository, never()).deleteById(any(), any());
    }

    @Test
    void deleteRate_providerRate_isDeletedByAnAdmin() {
        when(exchangeRateRepository.findVisibleById(USER, "shared"))
                .thenReturn(Optional.of(rateWithSource("shared", ExchangeRate.EXTERNAL_API)));

        exchangeRateService.deleteRate(USER, true, "shared");

        verify(exchangeRateRepository).deleteById(USER, "shared");
    }

    // --- refreshRate tests ---

    @Test
    void refreshRate_fetchesFromExternalAndSaves_bypassingDatabaseCache() {
        when(externalExchangeRateService.fetchRate("USD", "BRL", DATE)).thenReturn(Optional.of(new BigDecimal("5.75")));
        stubSaveExternal();

        var result = exchangeRateService.refreshRate("USD", "BRL", DATE);

        assertThat(result).isPresent();
        assertThat(result.get().rate()).isEqualByComparingTo(new BigDecimal("5.75"));
        assertThat(result.get().source()).isEqualTo("EXTERNAL_API");

        // Force-refresh must not consult the database cache first.
        verify(exchangeRateRepository, never()).findRate(any(), any(), any(), any());
        verify(exchangeRateRepository).saveExternal(any(ExchangeRate.class));
    }

    @Test
    void refreshRate_normalizesCurrencyCasing() {
        when(externalExchangeRateService.fetchRate("USD", "BRL", DATE)).thenReturn(Optional.of(new BigDecimal("5.75")));
        stubSaveExternal();

        var result = exchangeRateService.refreshRate("usd", "brl", DATE);

        assertThat(result).isPresent();
        assertThat(result.get().fromCurrency()).isEqualTo("USD");
        assertThat(result.get().toCurrency()).isEqualTo("BRL");
    }

    @Test
    void refreshRate_externalHasNoRate_returnsEmptyAndDoesNotSave() {
        when(externalExchangeRateService.fetchRate("USD", "BRL", DATE)).thenReturn(Optional.empty());

        var result = exchangeRateService.refreshRate("USD", "BRL", DATE);

        assertThat(result).isEmpty();
        verify(exchangeRateRepository, never()).saveExternal(any());
    }

    @Test
    void refreshRate_sameCurrency_throws() {
        assertThatThrownBy(() -> exchangeRateService.refreshRate("USD", "USD", DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("same currency");
        verifyNoInteractions(externalExchangeRateService);
    }

    // --- refreshAllKnownRates tests ---

    @Test
    void refreshAllKnownRates_refreshesTodayAndSettlesYesterday_inOneRequestPerPair() {
        when(exchangeRateRepository.findPairsToRefresh(USED_SINCE)).thenReturn(List.of(
                new CurrencyPair("USD", "BRL"),
                new CurrencyPair("EUR", "BRL")));
        when(externalExchangeRateService.fetchHistory("USD", "BRL", YESTERDAY, TODAY)).thenReturn(history("USD", "BRL",
                YESTERDAY.toString(), "5.70", TODAY.toString(), "5.75"));
        // No bar for yesterday: only today's rate is stored.
        when(externalExchangeRateService.fetchHistory("EUR", "BRL", YESTERDAY, TODAY))
                .thenReturn(history("EUR", "BRL", TODAY.toString(), "6.10"));
        stubSaveExternal();

        assertThat(exchangeRateService.refreshAllKnownRates()).isEqualTo(2);
        assertThat(items("exchange-rate-refresh", "refreshed")).isEqualTo(2);

        var captor = ArgumentCaptor.forClass(ExchangeRate.class);
        verify(exchangeRateRepository, times(3)).saveExternal(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(r -> r.fromCurrency() + "->" + r.toCurrency() + " " + r.effectiveDate() + " " + r.rate())
                .containsExactly(
                        "USD->BRL " + YESTERDAY + " 5.700000",
                        "USD->BRL " + TODAY + " 5.750000",
                        "EUR->BRL " + TODAY + " 6.100000");
        verify(externalExchangeRateService, never()).fetchRate(any(), any(), any());
        // Users' manual rates are separate rows: the sweep never looks them up.
        verify(exchangeRateRepository, never()).findRate(any(), any(), any(), any());
        assertThat(items("exchange-rate-refresh", "skipped")).isZero();
    }

    @Test
    void refreshAllKnownRates_continuesAfterSinglePairFailure() {
        when(exchangeRateRepository.findPairsToRefresh(USED_SINCE)).thenReturn(List.of(
                new CurrencyPair("USD", "BRL"),
                new CurrencyPair("EUR", "BRL")));
        when(externalExchangeRateService.fetchHistory("USD", "BRL", YESTERDAY, TODAY))
                .thenThrow(new IllegalStateException("boom"));
        when(externalExchangeRateService.fetchHistory("EUR", "BRL", YESTERDAY, TODAY))
                .thenReturn(history("EUR", "BRL", TODAY.toString(), "6.10"));
        stubSaveExternal();

        assertThat(exchangeRateService.refreshAllKnownRates()).isEqualTo(1);
        assertThat(items("exchange-rate-refresh", "failed")).isEqualTo(1);
        assertThat(items("exchange-rate-refresh", "refreshed")).isEqualTo(1);
    }

    @Test
    void refreshAllKnownRates_pairWithoutExternalRate_isNotCounted() {
        when(exchangeRateRepository.findPairsToRefresh(USED_SINCE)).thenReturn(List.of(
                new CurrencyPair("USD", "XXX")));
        when(externalExchangeRateService.fetchHistory("USD", "XXX", YESTERDAY, TODAY))
                .thenReturn(RateHistory.empty("USD", "XXX"));

        assertThat(exchangeRateService.refreshAllKnownRates()).isZero();
        assertThat(items("exchange-rate-refresh", "unavailable")).isEqualTo(1);
        verify(exchangeRateRepository, never()).saveExternal(any());
    }

    @Test
    void refreshAllKnownRates_inverseTickerAnswer_isStoredInItsDirection() {
        // Stored that way, the pair is refreshed in that direction from the
        // next run on: one request instead of two.
        when(exchangeRateRepository.findPairsToRefresh(USED_SINCE)).thenReturn(List.of(new CurrencyPair("BRL", "USD")));
        when(externalExchangeRateService.fetchHistory("BRL", "USD", YESTERDAY, TODAY))
                .thenReturn(history("USD", "BRL", TODAY.toString(), "5.75"));
        stubSaveExternal();

        assertThat(exchangeRateService.refreshAllKnownRates()).isEqualTo(1);

        var captor = ArgumentCaptor.forClass(ExchangeRate.class);
        verify(exchangeRateRepository).saveExternal(captor.capture());
        assertThat(captor.getValue().fromCurrency() + "->" + captor.getValue().toCurrency() + " " + captor.getValue().rate())
                .isEqualTo("USD->BRL 5.750000");
    }

    @Test
    void refreshAllKnownRates_noPairsInUse_returnsZeroWithoutFetching() {
        when(exchangeRateRepository.findPairsToRefresh(USED_SINCE)).thenReturn(List.of());

        assertThat(exchangeRateService.refreshAllKnownRates()).isZero();
        verifyNoInteractions(externalExchangeRateService);
    }

    // --- refetchStoredRates tests ---

    private static ExchangeRate external(String id, String from, String to, String rate, LocalDate date) {
        return new ExchangeRate(id, from, to, new BigDecimal(rate), date, "EXTERNAL_API", Instant.now());
    }

    @Test
    void refetchStoredRates_fetchesEachPairOnceAndOverwritesOnlyChangedRates() {
        var jan12 = LocalDate.of(2026, 1, 12);
        var dec1 = LocalDate.of(2026, 12, 1);
        when(exchangeRateRepository.findAllExternal()).thenReturn(List.of(
                external("usd-jan12", "USD", "BRL", "5.376000", jan12),
                external("usd-dec1", "USD", "BRL", "5.376000", dec1),
                external("eur-dec1", "EUR", "BRL", "6.100000", dec1)));
        when(externalExchangeRateService.fetchRates("USD", "BRL", List.of(jan12, dec1)))
                .thenReturn(Map.of(jan12, new BigDecimal("5.3760"), dec1, new BigDecimal("5.568600")));
        when(externalExchangeRateService.fetchRates("EUR", "BRL", List.of(dec1))).thenReturn(Map.of());
        when(exchangeRateRepository.updateExternalRate("usd-dec1", new BigDecimal("5.568600"))).thenReturn(1);

        var result = exchangeRateService.refetchStoredRates();

        assertThat(result).isEqualTo(new StoredRatesRefetch(2, 1, 1, 1));
        assertThat(items("exchange-rate-refetch", "changed")).isEqualTo(1);
        assertThat(items("exchange-rate-refetch", "unchanged")).isEqualTo(1);
        assertThat(items("exchange-rate-refetch", "unavailable")).isEqualTo(1);
        verify(exchangeRateRepository).updateExternalRate("usd-dec1", new BigDecimal("5.568600"));
        verify(exchangeRateRepository, never()).updateExternalRate(eq("usd-jan12"), any());
        verify(exchangeRateRepository, never()).updateExternalRate(eq("eur-dec1"), any());
        verify(exchangeRateRepository, never()).saveExternal(any());
    }

    @Test
    void refetchStoredRates_providerFailureForOnePair_countsItUnavailableAndContinues() {
        when(exchangeRateRepository.findAllExternal()).thenReturn(List.of(
                external("usd", "USD", "BRL", "5.0", DATE),
                external("eur", "EUR", "BRL", "6.0", DATE)));
        when(externalExchangeRateService.fetchRates("USD", "BRL", List.of(DATE)))
                .thenThrow(new IllegalStateException("boom"));
        when(externalExchangeRateService.fetchRates("EUR", "BRL", List.of(DATE)))
                .thenReturn(Map.of(DATE, new BigDecimal("6.2")));
        when(exchangeRateRepository.updateExternalRate("eur", new BigDecimal("6.200000"))).thenReturn(1);

        assertThat(exchangeRateService.refetchStoredRates()).isEqualTo(new StoredRatesRefetch(2, 1, 0, 1));
    }

    @Test
    void refetchStoredRates_rateDeletedMeanwhile_countsUnchanged() {
        when(exchangeRateRepository.findAllExternal()).thenReturn(List.of(external("usd", "USD", "BRL", "5.0", DATE)));
        when(externalExchangeRateService.fetchRates("USD", "BRL", List.of(DATE)))
                .thenReturn(Map.of(DATE, new BigDecimal("5.5")));
        // The update matches nothing: an admin deleted the row since it was read.
        when(exchangeRateRepository.updateExternalRate("usd", new BigDecimal("5.500000"))).thenReturn(0);

        assertThat(exchangeRateService.refetchStoredRates()).isEqualTo(new StoredRatesRefetch(1, 0, 1, 0));
    }

    @Test
    void refetchStoredRates_nothingStored_callsNoProvider() {
        when(exchangeRateRepository.findAllExternal()).thenReturn(List.of());

        assertThat(exchangeRateService.refetchStoredRates()).isEqualTo(new StoredRatesRefetch(0, 0, 0, 0));
        verifyNoInteractions(externalExchangeRateService);
    }
}
