package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.configuration.ExchangeRateProviderProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestToUriTemplate;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Provider behavior of ExternalExchangeRateService against a mock EODHD
 * server: the latest close on or before the date, the inverse-pair fallback,
 * unusable bars, and provider failures collapsing to Optional.empty().
 */
class ExternalExchangeRateServiceTest {

    private static final String TOKEN = "test-token";
    private static final LocalDate FRIDAY = LocalDate.of(2026, 1, 30);
    private static final String EOD_URL =
            "https://eodhd.com/api/eod/{ticker}?api_token={token}&fmt=json&from={from}&to={to}";

    private MockRestServiceServer server;
    private ExternalExchangeRateService service;

    @BeforeEach
    void setUp() {
        service = serviceWithToken(TOKEN);
    }

    private ExternalExchangeRateService serviceWithToken(String token) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        return new ExternalExchangeRateService(builder.build(), new ExchangeRateProviderProperties(null, token, null, null));
    }

    private static String bars(String... bars) {
        return "[" + String.join(",", bars) + "]";
    }

    private static String bar(String date, String close) {
        return "{\"date\":\"" + date + "\",\"open\":1,\"high\":1,\"low\":1,\"close\":" + close
                + ",\"adjusted_close\":" + close + ",\"volume\":100}";
    }

    @Test
    void usesTheCloseOfTheRequestedDate() {
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andExpect(method(GET))
                .andRespond(withSuccess(bars(
                        bar("2026-01-28", "5.30"),
                        bar("2026-01-29", "5.40"),
                        bar("2026-01-30", "5.5686")), MediaType.APPLICATION_JSON));

        var rate = service.fetchRate("USD", "BRL", FRIDAY);

        assertThat(rate).contains(new BigDecimal("5.568600"));
        server.verify();
    }

    @Test
    void dateWithoutBar_usesTheLastCloseBeforeIt() {
        LocalDate sunday = LocalDate.of(2026, 2, 1);
        server.expect(requestToUriTemplate(EOD_URL, "EURBRL.FOREX", TOKEN, "2026-01-22", "2026-02-01"))
                .andRespond(withSuccess(bars(
                        bar("2026-01-29", "6.10"),
                        bar("2026-01-30", "6.20")), MediaType.APPLICATION_JSON));

        var rate = service.fetchRate("EUR", "BRL", sunday);

        assertThat(rate).contains(new BigDecimal("6.200000"));
    }

    @Test
    void barsAfterTheDate_areIgnored() {
        // EODHD reinterprets parameters instead of rejecting them, so the
        // `to` bound is not trusted on its own.
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess(bars(
                        bar("2026-01-30", "5.50"),
                        bar("2026-02-02", "9.99")), MediaType.APPLICATION_JSON));

        var rate = service.fetchRate("USD", "BRL", FRIDAY);

        assertThat(rate).contains(new BigDecimal("5.500000"));
    }

    @Test
    void unusableBars_areSkipped() {
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess(bars(
                        bar("2026-01-27", "5.25"),
                        bar("2026-01-28", "0"),
                        bar("2026-01-29", "null"),
                        bar("not-a-date", "7.77")), MediaType.APPLICATION_JSON));

        var rate = service.fetchRate("USD", "BRL", FRIDAY);

        assertThat(rate).contains(new BigDecimal("5.250000"));
    }

    @Test
    void unknownPair_fallsBackToTheInvertedInversePair() {
        server.expect(requestToUriTemplate(EOD_URL, "BRLUSD.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess(bars(bar("2026-01-30", "5")), MediaType.APPLICATION_JSON));

        var rate = service.fetchRate("BRL", "USD", FRIDAY);

        assertThat(rate).contains(new BigDecimal("0.200000"));
        server.verify();
    }

    @Test
    void pairWithoutBars_fallsBackToTheInversePair() {
        server.expect(requestToUriTemplate(EOD_URL, "BRLJPY.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        server.expect(requestToUriTemplate(EOD_URL, "JPYBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess(bars(bar("2026-01-30", "0.0345")), MediaType.APPLICATION_JSON));

        var rate = service.fetchRate("BRL", "JPY", FRIDAY);

        assertThat(rate).contains(new BigDecimal("28.985507"));
        server.verify();
    }

    @Test
    void providerErrors_collapseToEmpty() {
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withServerError());
        server.expect(requestToUriTemplate(EOD_URL, "BRLUSD.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withServerError());

        var rate = service.fetchRate("USD", "BRL", FRIDAY);

        assertThat(rate).isEmpty();
        server.verify();
    }

    @Test
    void lowercaseCodes_areUppercasedInTheTicker() {
        server.expect(requestToUriTemplate(EOD_URL, "GBPBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess(bars(bar("2026-01-30", "7.1")), MediaType.APPLICATION_JSON));

        var rate = service.fetchRate("gbp", "brl", FRIDAY);

        assertThat(rate).contains(new BigDecimal("7.100000"));
    }

    @Test
    void blankToken_skipsTheProviderEntirely() {
        service = serviceWithToken("");

        var rate = service.fetchRate("USD", "BRL", FRIDAY);

        assertThat(rate).isEmpty();
        server.verify();
    }

    @Test
    void fetchRates_requestsThePairsWholeRangeOnce() {
        LocalDate jan12 = LocalDate.of(2026, 1, 12);
        LocalDate sunday = LocalDate.of(2026, 2, 1);
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2026-01-02", "2026-02-01"))
                .andRespond(withSuccess(bars(
                        bar("2026-01-09", "5.0"),
                        bar("2026-01-12", "5.1"),
                        bar("2026-01-29", "5.2"),
                        bar("2026-01-30", "5.3")), MediaType.APPLICATION_JSON));

        var rates = service.fetchRates("USD", "BRL", List.of(FRIDAY, sunday, jan12));

        assertThat(rates).containsExactlyInAnyOrderEntriesOf(Map.of(
                jan12, new BigDecimal("5.100000"),
                FRIDAY, new BigDecimal("5.300000"),
                sunday, new BigDecimal("5.300000")));
        server.verify();
    }

    @Test
    void fetchRates_dateWhoseLastBarIsOutsideTheLookback_isLeftOut() {
        LocalDate jan10 = LocalDate.of(2026, 1, 10);
        LocalDate jan25 = LocalDate.of(2026, 1, 25);
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2025-12-31", "2026-01-30"))
                .andRespond(withSuccess(bars(
                        bar("2025-12-31", "4.9"),
                        bar("2026-01-30", "5.3")), MediaType.APPLICATION_JSON));

        var rates = service.fetchRates("USD", "BRL", List.of(jan10, jan25, FRIDAY));

        // Jan 25's latest bar (Dec 31) is more than 10 days earlier.
        assertThat(rates).containsOnlyKeys(jan10, FRIDAY);
        assertThat(rates.get(jan10)).isEqualByComparingTo("4.9");
    }

    @Test
    void fetchRates_fallsBackToTheInversePairForTheWholeRange() {
        LocalDate thursday = FRIDAY.minusDays(1);
        server.expect(requestToUriTemplate(EOD_URL, "BRLUSD.FOREX", TOKEN, "2026-01-19", "2026-01-30"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2026-01-19", "2026-01-30"))
                .andRespond(withSuccess(bars(
                        bar("2026-01-29", "4"),
                        bar("2026-01-30", "5")), MediaType.APPLICATION_JSON));

        var rates = service.fetchRates("BRL", "USD", List.of(thursday, FRIDAY));

        assertThat(rates).containsExactlyInAnyOrderEntriesOf(Map.of(
                thursday, new BigDecimal("0.250000"),
                FRIDAY, new BigDecimal("0.200000")));
        server.verify();
    }

    @Test
    void fetchRates_noDates_makesNoRequest() {
        assertThat(service.fetchRates("USD", "BRL", List.of())).isEmpty();
        server.verify();
    }

    @Test
    void fetchHistory_returnsEveryCloseOfTheRangeInOneRequest() {
        server.expect(requestToUriTemplate(EOD_URL, "USDBRL.FOREX", TOKEN, "2025-01-20", "2026-01-30"))
                .andRespond(withSuccess(bars(
                        bar("2025-01-20", "6.05"),
                        bar("2025-07-01", "5.50"),
                        bar("2026-01-30", "5.5686")), MediaType.APPLICATION_JSON));

        var history = service.fetchHistory("usd", "brl", LocalDate.of(2025, 1, 30), FRIDAY);

        assertThat(history.fromCurrency() + history.toCurrency()).isEqualTo("USDBRL");
        assertThat(history.closes()).containsOnlyKeys(
                LocalDate.of(2025, 1, 20), LocalDate.of(2025, 7, 1), FRIDAY);
        server.verify();
    }

    @Test
    void fetchHistory_fromTheInverseTicker_keepsItsDirection() {
        // Stored as served: an inverted close would round to six decimals of 0.0345.
        server.expect(requestToUriTemplate(EOD_URL, "BRLJPY.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        server.expect(requestToUriTemplate(EOD_URL, "JPYBRL.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess(bars(bar("2026-01-30", "0.0345")), MediaType.APPLICATION_JSON));

        var history = service.fetchHistory("BRL", "JPY", FRIDAY, FRIDAY);

        assertThat(history.fromCurrency() + history.toCurrency()).isEqualTo("JPYBRL");
        assertThat(history.closes().get(FRIDAY)).isEqualByComparingTo("0.0345");
        assertThat(history.rateOn("BRL", FRIDAY)).contains(new BigDecimal("28.985507"));
        assertThat(history.rateOn("JPY", FRIDAY)).contains(new BigDecimal("0.034500"));
        server.verify();
    }

    @Test
    void fetchHistory_noDataEitherWay_isEmpty() {
        server.expect(requestToUriTemplate(EOD_URL, "USDXXX.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        server.expect(requestToUriTemplate(EOD_URL, "XXXUSD.FOREX", TOKEN, "2026-01-20", "2026-01-30"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        var history = service.fetchHistory("USD", "XXX", FRIDAY, FRIDAY);

        assertThat(history.isEmpty()).isTrue();
        assertThat(history.fromCurrency() + history.toCurrency()).isEqualTo("USDXXX");
        server.verify();
    }

    @Test
    void rateOn_usesTheLatestCloseWithinTheLookback() {
        var closes = new java.util.TreeMap<LocalDate, BigDecimal>();
        closes.put(LocalDate.of(2026, 1, 20), new BigDecimal("5.40"));
        var history = new ExternalExchangeRateService.RateHistory("USD", "BRL", closes);

        assertThat(history.rateOn("USD", FRIDAY)).contains(new BigDecimal("5.400000"));
        assertThat(history.rateOn("USD", LocalDate.of(2026, 1, 31))).isEmpty();
        assertThat(history.rateOn("USD", LocalDate.of(2026, 1, 19))).isEmpty();
    }
}
