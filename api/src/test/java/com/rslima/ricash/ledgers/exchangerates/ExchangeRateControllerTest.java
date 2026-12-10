package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.configuration.SecurityConfiguration;
import com.rslima.ricash.testsupport.WebTestConfiguration;
import com.toedter.spring.hateoas.jsonapi.JsonApiMediaTypeConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.rslima.ricash.testsupport.WebTestConfiguration.adminJwtFor;
import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ExchangeRateController.class)
@ImportAutoConfiguration(JsonApiMediaTypeConfiguration.class)
@Import({WebTestConfiguration.class, SecurityConfiguration.class, ExchangeRateMapperImpl.class})
class ExchangeRateControllerTest {

    private static final String USER = "user-1";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExchangeRateService exchangeRateService;

    @Autowired
    private JwtDecoder jwtDecoder;

    private static Jwt bearerJwt(String token, List<String> realmRoles) {
        return Jwt.withTokenValue(token)
                .header("alg", "none")
                .subject(USER)
                .claim("preferred_username", USER)
                .claim("realm_access", Map.of("roles", realmRoles))
                .build();
    }

    private ExchangeRate testRate() {
        return new ExchangeRate("rate-1", "USD", "BRL", new BigDecimal("5.750000"),
                LocalDate.of(2026, 1, 30), "MANUAL", Instant.now());
    }

    @Test
    void createExchangeRate_routesThroughService() throws Exception {
        when(exchangeRateService.saveManualRate(eq(USER), eq("usd"), eq("brl"), any(), eq(LocalDate.of(2026, 1, 30))))
                .thenReturn(testRate());

        mockMvc.perform(post("/v1/exchange-rates")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("{\"fromCurrency\":\"usd\",\"toCurrency\":\"brl\",\"rate\":5.75,\"effectiveDate\":\"2026-01-30\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id", is("rate-1")))
                .andExpect(jsonPath("$.data.attributes.fromCurrency", is("USD")))
                .andExpect(jsonPath("$.data.attributes.toCurrency", is("BRL")));
    }

    @Test
    void fetchExchangeRate_admin_savesTheProviderRate() throws Exception {
        var fetched = new ExchangeRate("rate-2", "USD", "BRL", new BigDecimal("5.750000"),
                LocalDate.of(2026, 1, 30), ExchangeRate.EXTERNAL_API, Instant.now());
        when(exchangeRateService.refreshRate("USD", "BRL", LocalDate.of(2026, 1, 30))).thenReturn(Optional.of(fetched));

        mockMvc.perform(post("/v1/exchange-rates/fetch")
                        .with(adminJwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("{\"fromCurrency\":\"USD\",\"toCurrency\":\"BRL\",\"date\":\"2026-01-30\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id", is("rate-2")))
                .andExpect(jsonPath("$.data.attributes.source", is("EXTERNAL_API")));
    }

    @Test
    void fetchExchangeRate_withoutTheAdminRole_isForbidden() throws Exception {
        mockMvc.perform(post("/v1/exchange-rates/fetch")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("{\"fromCurrency\":\"USD\",\"toCurrency\":\"BRL\",\"date\":\"2026-01-30\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(exchangeRateService);
    }

    @Test
    void fetchExchangeRate_notAvailable_returns404() throws Exception {
        when(exchangeRateService.refreshRate(any(), any(), any())).thenReturn(Optional.empty());

        mockMvc.perform(post("/v1/exchange-rates/fetch")
                        .with(adminJwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("{\"fromCurrency\":\"USD\",\"toCurrency\":\"BRL\",\"date\":\"2026-01-30\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errors[0].status", is("404")));
    }

    @Test
    void refetchStoredRates_admin_reportsTheCounts() throws Exception {
        when(exchangeRateService.refetchStoredRates()).thenReturn(new StoredRatesRefetch(2, 5, 3, 1));

        mockMvc.perform(post("/v1/exchange-rates/refetch")
                        .with(adminJwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type", is("exchange-rate-refetches")))
                .andExpect(jsonPath("$.data.id").isNotEmpty())
                .andExpect(jsonPath("$.data.attributes.pairs", is(2)))
                .andExpect(jsonPath("$.data.attributes.changed", is(5)))
                .andExpect(jsonPath("$.data.attributes.unchanged", is(3)))
                .andExpect(jsonPath("$.data.attributes.unavailable", is(1)));
    }

    @Test
    void refetchStoredRates_withoutTheAdminRole_isForbidden() throws Exception {
        mockMvc.perform(post("/v1/exchange-rates/refetch")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isForbidden());

        verifyNoInteractions(exchangeRateService);
    }

    /**
     * Through a real bearer header, so the token's roles claim goes through
     * SecurityConfiguration's own converter and the configured claim path.
     */
    @Test
    void refetchStoredRates_bearerToken_onlyTheAdminRolePasses() throws Exception {
        when(exchangeRateService.refetchStoredRates()).thenReturn(new StoredRatesRefetch(0, 0, 0, 0));
        when(jwtDecoder.decode("admin-token")).thenReturn(bearerJwt("admin-token", List.of("admin")));
        when(jwtDecoder.decode("user-token")).thenReturn(bearerJwt("user-token", List.of("offline_access")));

        mockMvc.perform(post("/v1/exchange-rates/refetch").accept(JSON_API_VALUE)
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(exchangeRateService);

        mockMvc.perform(post("/v1/exchange-rates/refetch").accept(JSON_API_VALUE)
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk());
        verify(exchangeRateService).refetchStoredRates();
    }

    @Test
    void refetchStoredRates_withoutAuthentication_isRejected() throws Exception {
        // Unauthenticated POSTs are refused with 403, as for POST /v1/ledgers.
        mockMvc.perform(post("/v1/exchange-rates/refetch").accept(JSON_API_VALUE))
                .andExpect(status().isForbidden());

        verifyNoInteractions(exchangeRateService);
    }

    @Test
    void deleteExchangeRate_routesThroughServiceWithTheCallersRole() throws Exception {
        mockMvc.perform(delete("/v1/exchange-rates/rate-1")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isNoContent());
        verify(exchangeRateService).deleteRate(USER, false, "rate-1");

        mockMvc.perform(delete("/v1/exchange-rates/rate-2")
                        .with(adminJwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isNoContent());
        verify(exchangeRateService).deleteRate(USER, true, "rate-2");
    }

    @Test
    void deleteExchangeRate_refusedByTheService_isForbidden() throws Exception {
        // The service refuses a provider rate to a non-admin; the security
        // filter answers that with the same 403 as the admin URL rules.
        doThrow(new AccessDeniedException("admin only"))
                .when(exchangeRateService).deleteRate(USER, false, "shared");

        mockMvc.perform(delete("/v1/exchange-rates/shared")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteExchangeRate_unknownRate_returns404() throws Exception {
        doThrow(new ExchangeRateNotFoundException("missing"))
                .when(exchangeRateService).deleteRate(USER, false, "missing");

        mockMvc.perform(delete("/v1/exchange-rates/missing")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errors[0].status", is("404")));
    }

    @Test
    void listExchangeRates_returnsPagedRates() throws Exception {
        when(exchangeRateService.listRates(eq(USER), any()))
                .thenReturn(new PageImpl<>(List.of(testRate()), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/v1/exchange-rates")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.meta.page.totalElements", is(1)));
    }

    @Test
    void listPairs_returnsEachPairWithAStableId() throws Exception {
        when(exchangeRateService.listPairs(USER))
                .thenReturn(List.of(new CurrencyPair("EUR", "BRL"), new CurrencyPair("USD", "BRL")));

        mockMvc.perform(get("/v1/exchange-rates/pairs")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].type", is("currency-pairs")))
                .andExpect(jsonPath("$.data[0].id", is("EUR-BRL")))
                .andExpect(jsonPath("$.data[1].attributes.fromCurrency", is("USD")))
                .andExpect(jsonPath("$.data[1].attributes.toCurrency", is("BRL")));
    }

    @Test
    void history_returnsThePairsSeriesFromTheSinceDate() throws Exception {
        when(exchangeRateService.history(USER, "usd", "brl", LocalDate.of(2026, 1, 1))).thenReturn(List.of(testRate()));

        mockMvc.perform(get("/v1/exchange-rates/history")
                        .param("fromCurrency", "usd")
                        .param("toCurrency", "brl")
                        .param("since", "2026-01-01")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].attributes.rate", is(5.75)))
                .andExpect(jsonPath("$.data[0].attributes.effectiveDate", is("2026-01-30")));
    }

    @Test
    void history_withoutSince_readsTheWholeSeries() throws Exception {
        when(exchangeRateService.history(USER, "USD", "BRL", null)).thenReturn(List.of());

        mockMvc.perform(get("/v1/exchange-rates/history")
                        .param("fromCurrency", "USD")
                        .param("toCurrency", "BRL")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        verify(exchangeRateService).history(USER, "USD", "BRL", null);
    }

    @Test
    void history_withoutThePair_returns400() throws Exception {
        mockMvc.perform(get("/v1/exchange-rates/history")
                        .param("fromCurrency", "USD")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(exchangeRateService);
    }
}
