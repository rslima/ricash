package com.rslima.ricash.ledgers.exchangerates;

import com.rslima.ricash.TestRicashApplication;
import com.rslima.ricash.testsupport.DbFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.rslima.ricash.testsupport.WebTestConfiguration.adminJwtFor;
import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-tenant rules for exchange rates: a user's manual rates are theirs
 * alone (never listed, charted, deleted or used in conversions for anyone
 * else), and the provider rates everyone shares can be removed only by an
 * admin.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class ExchangeRateOwnershipTest {

    private static final String OWNER = "user-a";
    private static final String ATTACKER = "user-b";
    private static final LocalDate MAR_10 = LocalDate.of(2026, 3, 10);
    private static final LocalDate MAR_11 = LocalDate.of(2026, 3, 11);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void setUp() {
        var fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        jdbcClient.sql("DELETE FROM exchange_rates").update();
        fixtures.insertUser(OWNER);
        fixtures.insertUser(ATTACKER);
        fixtures.insertLedger("ledger-a", OWNER, "A Main", "BRL");
        fixtures.insertLedger("ledger-b", ATTACKER, "B Main", "BRL");
        for (var ledger : new String[] {"a", "b"}) {
            fixtures.insertAccount("acc-" + ledger + "-brl", "ledger-" + ledger, null, "Checking", "BRL", "ASSET");
            fixtures.insertAccount("acc-" + ledger + "-usd", "ledger-" + ledger, null, "Dollars", "USD", "ASSET");
        }

        fixtures.insertProviderExchangeRate("rate-provider", "USD", "BRL", "5.00", MAR_10);
        fixtures.insertManualExchangeRate("rate-a", OWNER, "USD", "BRL", "6.00", MAR_11);
        fixtures.insertManualExchangeRate("rate-a-gbp", OWNER, "GBP", "BRL", "7.00", MAR_11);
    }

    // --- reads ---

    @Test
    void owner_seesProviderRatesAndTheirOwn() throws Exception {
        mockMvc.perform(get("/v1/exchange-rates").with(jwtFor(OWNER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", containsInAnyOrder("rate-provider", "rate-a", "rate-a-gbp")))
                .andExpect(jsonPath("$.meta.page.totalElements", is(3)));
    }

    @Test
    void otherUser_doesNotSeeForeignManualRates() throws Exception {
        mockMvc.perform(get("/v1/exchange-rates").with(jwtFor(ATTACKER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id", is("rate-provider")))
                .andExpect(jsonPath("$.meta.page.totalElements", is(1)));

        mockMvc.perform(get("/v1/exchange-rates/pairs").with(jwtFor(ATTACKER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", containsInAnyOrder("USD-BRL")));

        mockMvc.perform(get("/v1/exchange-rates/history")
                        .param("fromCurrency", "USD").param("toCurrency", "BRL")
                        .with(jwtFor(ATTACKER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", containsInAnyOrder("rate-provider")));
    }

    // --- deletes ---

    @Test
    void otherUser_cannotDeleteForeignManualRate() throws Exception {
        mockMvc.perform(delete("/v1/exchange-rates/rate-a").with(jwtFor(ATTACKER)).accept(JSON_API_VALUE))
                .andExpect(status().isNotFound());
        // Not even with the admin role: an admin manages provider rates, not
        // other users' own.
        mockMvc.perform(delete("/v1/exchange-rates/rate-a").with(adminJwtFor(ATTACKER)).accept(JSON_API_VALUE))
                .andExpect(status().isNotFound());

        assertThat(rateCount("rate-a")).isEqualTo(1);
    }

    @Test
    void owner_canDeleteOwnManualRate() throws Exception {
        mockMvc.perform(delete("/v1/exchange-rates/rate-a").with(jwtFor(OWNER)).accept(JSON_API_VALUE))
                .andExpect(status().isNoContent());

        assertThat(rateCount("rate-a")).isZero();
    }

    @Test
    void userWithoutTheAdminRole_cannotDeleteAProviderRate() throws Exception {
        mockMvc.perform(delete("/v1/exchange-rates/rate-provider").with(jwtFor(OWNER)).accept(JSON_API_VALUE))
                .andExpect(status().isForbidden());

        assertThat(rateCount("rate-provider")).isEqualTo(1);
    }

    @Test
    void admin_canDeleteAProviderRate() throws Exception {
        mockMvc.perform(delete("/v1/exchange-rates/rate-provider").with(adminJwtFor(ATTACKER)).accept(JSON_API_VALUE))
                .andExpect(status().isNoContent());

        assertThat(rateCount("rate-provider")).isZero();
    }

    // --- writes ---

    @Test
    void otherUser_enteringARateForTheSameDay_leavesTheOwnersAndTheProvidersAlone() throws Exception {
        mockMvc.perform(post("/v1/exchange-rates")
                        .with(jwtFor(ATTACKER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"fromCurrency":"USD","toCurrency":"BRL","rate":9.99,"effectiveDate":"2026-03-11"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.attributes.source", is("MANUAL")));

        assertThat(rate("rate-a")).isEqualByComparingTo("6.00");
        assertThat(rate("rate-provider")).isEqualByComparingTo("5.00");
        assertThat(jdbcClient.sql("SELECT user_id FROM exchange_rates WHERE rate = 9.99")
                .query(String.class).single()).isEqualTo(ATTACKER);
    }

    // --- conversions ---

    @Test
    void conversions_useTheLedgerOwnersManualRate_neverAnotherUsers() throws Exception {
        postUsdTransaction("a-main", OWNER);
        postUsdTransaction("b-main", ATTACKER);

        // 100 USD on the BRL account: the owner's own 6.00 for the day, the
        // other user's latest provider rate (5.00 from the day before).
        assertThat(convertedAmount("ledger-a")).isEqualByComparingTo("600.00");
        assertThat(convertedAmount("ledger-b")).isEqualByComparingTo("500.00");
    }

    private void postUsdTransaction(String ledgerSlug, String user) throws Exception {
        mockMvc.perform(post("/v1/ledgers/" + ledgerSlug + "/transactions")
                        .with(jwtFor(user))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"date":"2026-03-11","description":"Test","entries":[
                                  {"accountId":"acc-%1$s-brl","amount":100.00,"currency":"USD","type":"DEBIT"},
                                  {"accountId":"acc-%1$s-usd","amount":100.00,"currency":"USD","type":"CREDIT"}
                                ]}
                                """.formatted(ledgerSlug.substring(0, 1))))
                .andExpect(status().isCreated());
    }

    private BigDecimal convertedAmount(String ledgerId) {
        return jdbcClient.sql("""
                        SELECT te.to_amount
                        FROM transaction_entries te
                        JOIN transactions t ON t.id = te.transaction_id
                        WHERE t.ledger_id = :ledgerId AND te.to_currency = 'BRL'
                        """)
                .param("ledgerId", ledgerId)
                .query(BigDecimal.class).single();
    }

    private long rateCount(String id) {
        return jdbcClient.sql("SELECT COUNT(*) FROM exchange_rates WHERE id = :id")
                .param("id", id).query(Long.class).single();
    }

    private BigDecimal rate(String id) {
        return jdbcClient.sql("SELECT rate FROM exchange_rates WHERE id = :id")
                .param("id", id).query(BigDecimal.class).single();
    }
}
