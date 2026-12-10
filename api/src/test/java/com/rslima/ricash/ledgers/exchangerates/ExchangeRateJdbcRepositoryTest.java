package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.TestRicashApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@Import(TestRicashApplication.class)
class ExchangeRateJdbcRepositoryTest {

    private static final String ALICE = "rates-alice";
    private static final String BOB = "rates-bob";

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ExchangeRateRepository exchangeRateRepository;

    @BeforeEach
    void setUp() {
        // Provider rates are shared rows, deliberately left alone by
        // DbFixtures.cleanAll; this suite owns the whole table.
        jdbcClient.sql("DELETE FROM exchange_rates").update();
        jdbcClient.sql("DELETE FROM users WHERE id IN (:ids)").param("ids", List.of(ALICE, BOB)).update();
        jdbcClient.sql("INSERT INTO users (id) VALUES (:alice), (:bob)")
                .param("alice", ALICE).param("bob", BOB).update();
    }

    private ExchangeRate rate(String from, String to, String rate, LocalDate date) {
        return new ExchangeRate(null, from, to, new BigDecimal(rate), date, null, Instant.now());
    }

    private ExchangeRate provider(String from, String to, String rate, LocalDate date) {
        return exchangeRateRepository.saveExternal(rate(from, to, rate, date));
    }

    private ExchangeRate manual(String userId, String from, String to, String rate, LocalDate date) {
        return exchangeRateRepository.saveManual(userId, rate(from, to, rate, date));
    }

    // --- saves ---

    @Test
    void saveExternal_storesAProviderRateAndUpsertsItInPlace() {
        var first = provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        var second = provider("USD", "BRL", "5.75", LocalDate.of(2026, 7, 14));

        assertThat(first.source()).isEqualTo(ExchangeRate.EXTERNAL_API);
        // The stored row keeps its id and takes the new value.
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.rate()).isEqualByComparingTo("5.75");
        assertThat(jdbcClient.sql("SELECT COUNT(*) FROM exchange_rates WHERE user_id IS NULL")
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void saveManual_storesOneRatePerUserBesideTheProviderRate() {
        var date = LocalDate.of(2026, 7, 14);
        var shared = provider("USD", "BRL", "5.70", date);
        var alices = manual(ALICE, "USD", "BRL", "5.60", date);
        var bobs = manual(BOB, "USD", "BRL", "5.50", date);
        var alicesAgain = manual(ALICE, "USD", "BRL", "5.65", date);

        assertThat(alices.source()).isEqualTo(ExchangeRate.MANUAL);
        assertThat(alicesAgain.id()).isEqualTo(alices.id());
        assertThat(alicesAgain.rate()).isEqualByComparingTo("5.65");
        assertThat(jdbcClient.sql("SELECT id, user_id, rate FROM exchange_rates ORDER BY id")
                .query((rs, n) -> tuple(rs.getString("id"), rs.getString("user_id"), rs.getBigDecimal("rate")))
                .list())
                .containsExactlyInAnyOrder(
                        tuple(shared.id(), null, new BigDecimal("5.700000")),
                        tuple(alices.id(), ALICE, new BigDecimal("5.650000")),
                        tuple(bobs.id(), BOB, new BigDecimal("5.500000")));
    }

    @Test
    void schemaRejectsAManualRateWithoutAnOwnerAndAProviderRateWithOne() {
        assertThatThrownBy(() -> jdbcClient.sql("""
                INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source)
                VALUES ('x', 'USD', 'BRL', 5, DATE '2026-07-14', 'MANUAL')
                """).update()).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcClient.sql("""
                INSERT INTO exchange_rates (id, from_currency, to_currency, rate, effective_date, source, user_id)
                VALUES ('y', 'USD', 'BRL', 5, DATE '2026-07-14', 'EXTERNAL_API', :user)
                """).param("user", ALICE).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingAUserDeletesTheirManualRates() {
        manual(ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 14));
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));

        jdbcClient.sql("DELETE FROM users WHERE id = :id").param("id", ALICE).update();

        assertThat(jdbcClient.sql("SELECT source FROM exchange_rates").query(String.class).list())
                .containsExactly(ExchangeRate.EXTERNAL_API);
    }

    // --- lookups ---

    @Test
    void findRate_takesTheLatestRateOnOrBeforeTheDate_theUsersOwnWinningTheSameDay() {
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 13));
        manual(ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 14));
        provider("USD", "BRL", "5.75", LocalDate.of(2026, 7, 14));
        // Bob's later rate is not Alice's to use.
        manual(BOB, "USD", "BRL", "9.99", LocalDate.of(2026, 7, 15));

        assertThat(exchangeRateRepository.findRate(ALICE, "USD", "BRL", LocalDate.of(2026, 7, 15)))
                .get().extracting(ExchangeRate::rate, ExchangeRate::source)
                .containsExactly(new BigDecimal("5.600000"), ExchangeRate.MANUAL);
        assertThat(exchangeRateRepository.findRate(BOB, "USD", "BRL", LocalDate.of(2026, 7, 14)))
                .get().extracting(ExchangeRate::rate, ExchangeRate::source)
                .containsExactly(new BigDecimal("5.750000"), ExchangeRate.EXTERNAL_API);
        assertThat(exchangeRateRepository.findRate(BOB, "USD", "BRL", LocalDate.of(2026, 7, 15)))
                .get().extracting(ExchangeRate::rate)
                .isEqualTo(new BigDecimal("9.990000"));
        assertThat(exchangeRateRepository.findRate(ALICE, "USD", "BRL", LocalDate.of(2026, 7, 12))).isEmpty();
    }

    @Test
    void findAll_listsProviderRatesAndTheUsersOwn() {
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        manual(ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 14));
        manual(BOB, "EUR", "BRL", "6.00", LocalDate.of(2026, 7, 15));

        var page = exchangeRateRepository.findAll(ALICE, PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent())
                .extracting(ExchangeRate::fromCurrency, ExchangeRate::source)
                .containsExactly(tuple("USD", ExchangeRate.EXTERNAL_API), tuple("USD", ExchangeRate.MANUAL));
    }

    @Test
    void findVisibleById_andDeleteById_reachOnlyProviderRatesAndTheUsersOwn() {
        var shared = provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        var bobs = manual(BOB, "USD", "BRL", "5.50", LocalDate.of(2026, 7, 14));

        assertThat(exchangeRateRepository.findVisibleById(ALICE, shared.id())).isPresent();
        assertThat(exchangeRateRepository.findVisibleById(ALICE, bobs.id())).isEmpty();
        assertThat(exchangeRateRepository.findVisibleById(BOB, bobs.id())).isPresent();

        exchangeRateRepository.deleteById(ALICE, bobs.id());
        assertThat(exchangeRateRepository.findVisibleById(BOB, bobs.id())).isPresent();

        exchangeRateRepository.deleteById(BOB, bobs.id());
        assertThat(exchangeRateRepository.findVisibleById(BOB, bobs.id())).isEmpty();
    }

    @Test
    void findDistinctPairs_listsThePairsTheUserSees() {
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        provider("BRL", "USD", "0.17", LocalDate.of(2026, 7, 15));
        manual(ALICE, "GBP", "BRL", "7.00", LocalDate.of(2026, 7, 15));
        manual(BOB, "CHF", "BRL", "6.50", LocalDate.of(2026, 7, 15));

        assertThat(exchangeRateRepository.findDistinctPairs(ALICE)).containsExactly(
                new CurrencyPair("BRL", "USD"),
                new CurrencyPair("GBP", "BRL"),
                new CurrencyPair("USD", "BRL"));
    }

    @Test
    void findHistory_returnsOnePointPerDay_theUsersOwnWhereTheyEnteredOne() {
        provider("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15));
        manual(ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 13));
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        manual(ALICE, "USD", "BRL", "5.72", LocalDate.of(2026, 7, 14));
        manual(BOB, "USD", "BRL", "9.99", LocalDate.of(2026, 7, 16));
        // Neither the inverse nor another pair belongs to the series.
        provider("BRL", "USD", "0.17", LocalDate.of(2026, 7, 14));
        provider("EUR", "BRL", "6.10", LocalDate.of(2026, 7, 14));

        assertThat(exchangeRateRepository.findHistory(ALICE, "USD", "BRL", null))
                .extracting(ExchangeRate::effectiveDate, ExchangeRate::rate)
                .containsExactly(
                        tuple(LocalDate.of(2026, 7, 13), new BigDecimal("5.600000")),
                        tuple(LocalDate.of(2026, 7, 14), new BigDecimal("5.720000")),
                        tuple(LocalDate.of(2026, 7, 15), new BigDecimal("5.750000")));
    }

    @Test
    void findHistory_startsOnTheSinceDateInclusive() {
        provider("USD", "BRL", "5.60", LocalDate.of(2026, 7, 13));
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        provider("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15));

        assertThat(exchangeRateRepository.findHistory(ALICE, "USD", "BRL", LocalDate.of(2026, 7, 14)))
                .extracting(ExchangeRate::effectiveDate)
                .containsExactly(LocalDate.of(2026, 7, 14), LocalDate.of(2026, 7, 15));
    }

    // --- provider sweeps ---

    @Test
    void findDistinctExternalPairs_collapsesDatesAndOrdersByPair() {
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        provider("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15));
        provider("EUR", "BRL", "6.10", LocalDate.of(2026, 7, 15));
        provider("BRL", "USD", "0.17", LocalDate.of(2026, 7, 15));

        assertThat(exchangeRateRepository.findDistinctExternalPairs()).containsExactly(
                new CurrencyPair("BRL", "USD"),
                new CurrencyPair("EUR", "BRL"),
                new CurrencyPair("USD", "BRL"));
    }

    @Test
    void findDistinctExternalPairs_ignoresManualOnlyPairs() {
        // A pair a user only ever maintained by hand stays user-managed.
        manual(ALICE, "GBP", "BRL", "7.00", LocalDate.of(2026, 7, 15));
        // A manual rate on an externally served pair does not unenroll it.
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        manual(ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 15));

        assertThat(exchangeRateRepository.findDistinctExternalPairs()).containsExactly(
                new CurrencyPair("USD", "BRL"));
    }

    @Test
    void findAllExternal_listsProviderRatesByPairAndDate() {
        provider("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15));
        provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        provider("EUR", "BRL", "6.10", LocalDate.of(2026, 7, 15));
        manual(ALICE, "GBP", "BRL", "7.00", LocalDate.of(2026, 7, 15));

        assertThat(exchangeRateRepository.findAllExternal())
                .extracting(ExchangeRate::fromCurrency, ExchangeRate::effectiveDate)
                .containsExactly(
                        tuple("EUR", LocalDate.of(2026, 7, 15)),
                        tuple("USD", LocalDate.of(2026, 7, 14)),
                        tuple("USD", LocalDate.of(2026, 7, 15)));
    }

    @Test
    void updateExternalRate_overwritesProviderRatesOnly() {
        var external = provider("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14));
        var alices = manual(ALICE, "USD", "BRL", "5.60", LocalDate.of(2026, 7, 14));

        assertThat(exchangeRateRepository.updateExternalRate(external.id(), new BigDecimal("5.712300"))).isEqualTo(1);
        assertThat(exchangeRateRepository.updateExternalRate(alices.id(), new BigDecimal("9.990000"))).isZero();

        assertThat(exchangeRateRepository.findRate(BOB, "USD", "BRL", LocalDate.of(2026, 7, 14)))
                .get().extracting(ExchangeRate::rate)
                .isEqualTo(new BigDecimal("5.712300"));
        assertThat(exchangeRateRepository.findRate(ALICE, "USD", "BRL", LocalDate.of(2026, 7, 14)))
                .get().extracting(ExchangeRate::rate)
                .isEqualTo(new BigDecimal("5.600000"));
    }

    @Test
    void findDistinctExternalPairs_emptyTable_returnsEmptyList() {
        assertThat(exchangeRateRepository.findDistinctExternalPairs()).isEmpty();
    }
}
