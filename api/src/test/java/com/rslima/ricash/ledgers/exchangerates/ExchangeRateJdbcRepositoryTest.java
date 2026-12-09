package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.TestRicashApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@Import(TestRicashApplication.class)
class ExchangeRateJdbcRepositoryTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ExchangeRateRepository exchangeRateRepository;

    @BeforeEach
    void setUp() {
        // Exchange rates are global rows, deliberately left alone by
        // DbFixtures.cleanAll; this suite owns the whole table.
        jdbcClient.sql("DELETE FROM exchange_rates").update();
    }

    private ExchangeRate rate(String from, String to, String rate, LocalDate date, String source) {
        return new ExchangeRate(null, from, to, new BigDecimal(rate), date, source, Instant.now());
    }

    @Test
    void findDistinctExternalPairs_collapsesDatesAndOrdersByPair() {
        exchangeRateRepository.save(rate("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("EUR", "BRL", "6.10", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("BRL", "USD", "0.17", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));

        assertThat(exchangeRateRepository.findDistinctExternalPairs()).containsExactly(
                new CurrencyPair("BRL", "USD"),
                new CurrencyPair("EUR", "BRL"),
                new CurrencyPair("USD", "BRL"));
    }

    @Test
    void findDistinctExternalPairs_ignoresManualOnlyPairs() {
        // A pair the user only ever maintained by hand stays user-managed.
        exchangeRateRepository.save(rate("GBP", "BRL", "7.00", LocalDate.of(2026, 7, 15), "MANUAL"));
        // A manual override on an externally served pair does not unenroll it.
        exchangeRateRepository.save(rate("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.60", LocalDate.of(2026, 7, 15), "MANUAL"));

        assertThat(exchangeRateRepository.findDistinctExternalPairs()).containsExactly(
                new CurrencyPair("USD", "BRL"));
    }

    @Test
    void findAllExternal_listsProviderRatesByPairAndDate() {
        exchangeRateRepository.save(rate("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("EUR", "BRL", "6.10", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("GBP", "BRL", "7.00", LocalDate.of(2026, 7, 15), "MANUAL"));

        assertThat(exchangeRateRepository.findAllExternal())
                .extracting(ExchangeRate::fromCurrency, ExchangeRate::effectiveDate)
                .containsExactly(
                        tuple("EUR", LocalDate.of(2026, 7, 15)),
                        tuple("USD", LocalDate.of(2026, 7, 14)),
                        tuple("USD", LocalDate.of(2026, 7, 15)));
    }

    @Test
    void updateExternalRate_overwritesProviderRatesOnly() {
        var external = exchangeRateRepository.save(rate("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        var manual = exchangeRateRepository.save(rate("USD", "BRL", "5.60", LocalDate.of(2026, 7, 15), "MANUAL"));

        assertThat(exchangeRateRepository.updateExternalRate(external.id(), new BigDecimal("5.712300"))).isEqualTo(1);
        assertThat(exchangeRateRepository.updateExternalRate(manual.id(), new BigDecimal("9.990000"))).isZero();

        assertThat(exchangeRateRepository.findRate("USD", "BRL", LocalDate.of(2026, 7, 14)))
                .get().extracting(ExchangeRate::rate, ExchangeRate::source)
                .containsExactly(new BigDecimal("5.712300"), "EXTERNAL_API");
        assertThat(exchangeRateRepository.findRate("USD", "BRL", LocalDate.of(2026, 7, 15)))
                .get().extracting(ExchangeRate::rate, ExchangeRate::source)
                .containsExactly(new BigDecimal("5.600000"), "MANUAL");
    }

    @Test
    void findDistinctPairs_listsEveryPairWhateverItsSource() {
        exchangeRateRepository.save(rate("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("GBP", "BRL", "7.00", LocalDate.of(2026, 7, 15), "MANUAL"));
        exchangeRateRepository.save(rate("BRL", "USD", "0.17", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));

        assertThat(exchangeRateRepository.findDistinctPairs()).containsExactly(
                new CurrencyPair("BRL", "USD"),
                new CurrencyPair("GBP", "BRL"),
                new CurrencyPair("USD", "BRL"));
    }

    @Test
    void findHistory_returnsOnePairInDateOrder() {
        exchangeRateRepository.save(rate("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.60", LocalDate.of(2026, 7, 13), "MANUAL"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        // Neither the inverse nor another pair belongs to the series.
        exchangeRateRepository.save(rate("BRL", "USD", "0.17", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("EUR", "BRL", "6.10", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));

        assertThat(exchangeRateRepository.findHistory("USD", "BRL", null))
                .extracting(ExchangeRate::effectiveDate, ExchangeRate::source)
                .containsExactly(
                        tuple(LocalDate.of(2026, 7, 13), "MANUAL"),
                        tuple(LocalDate.of(2026, 7, 14), "EXTERNAL_API"),
                        tuple(LocalDate.of(2026, 7, 15), "EXTERNAL_API"));
    }

    @Test
    void findHistory_startsOnTheSinceDateInclusive() {
        exchangeRateRepository.save(rate("USD", "BRL", "5.60", LocalDate.of(2026, 7, 13), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.70", LocalDate.of(2026, 7, 14), "EXTERNAL_API"));
        exchangeRateRepository.save(rate("USD", "BRL", "5.75", LocalDate.of(2026, 7, 15), "EXTERNAL_API"));

        assertThat(exchangeRateRepository.findHistory("USD", "BRL", LocalDate.of(2026, 7, 14)))
                .extracting(ExchangeRate::effectiveDate)
                .containsExactly(LocalDate.of(2026, 7, 14), LocalDate.of(2026, 7, 15));
    }

    @Test
    void findDistinctExternalPairs_emptyTable_returnsEmptyList() {
        assertThat(exchangeRateRepository.findDistinctExternalPairs()).isEmpty();
    }
}
