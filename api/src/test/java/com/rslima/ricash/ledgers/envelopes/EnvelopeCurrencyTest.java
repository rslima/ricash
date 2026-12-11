package com.rslima.ricash.ledgers.envelopes;

import com.jayway.jsonpath.JsonPath;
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
import java.util.List;
import java.util.Map;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Envelope budgets in a multi-currency ledger (V18): spending counts in the
 * envelope's currency, whatever the paying account's; To Be Budgeted never
 * adds one currency to another; an envelope with activity keeps its currency.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class EnvelopeCurrencyTest {

    private static final String USER = "user-1";
    private static final String BUDGET = "/v1/ledgers/main/budget?year=2026&month=3";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void setUp() {
        var fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(USER);
        fixtures.insertLedger("ledger-1", USER, "Main", "BRL");

        fixtures.insertAccount("checking", "ledger-1", null, "Checking", "BRL", "ASSET");
        fixtures.insertAccount("card", "ledger-1", null, "Card", "USD", "LIABILITY");
        fixtures.insertAccount("food", "ledger-1", null, "Food", "BRL", "EXPENSE");
        fixtures.insertAccount("abroad", "ledger-1", null, "Abroad", "USD", "EXPENSE");
        fixtures.insertAccount("salary", "ledger-1", null, "Salary", "BRL", "INCOME");
        fixtures.insertAccount("freelance", "ledger-1", null, "Freelance", "USD", "INCOME");

        fixtures.insertEnvelope("groceries", "ledger-1", "Groceries", "BRL");
        fixtures.insertEnvelope("trip", "ledger-1", "Trip", "USD");
        fixtures.insertEnvelopeAllocation("groceries", 2026, 3, "500.00");
        fixtures.insertEnvelopeAllocation("trip", 2026, 3, "30.00");

        fixtures.insertProviderExchangeRate("usd-brl", "USD", "BRL", "5.000000", LocalDate.of(2026, 3, 1));
    }

    @Test
    void spendingCountsInTheEnvelopeCurrency() throws Exception {
        // 100 BRL from a BRL account: the amount itself
        postTransaction("""
                {"accountId":"food","amount":100,"currency":"BRL","type":"DEBIT","envelopeId":"groceries"},
                {"accountId":"checking","amount":100,"currency":"BRL","type":"CREDIT"}""");
        // 100 BRL charged to a USD account: the original BRL amount, not the 20 USD
        postTransaction("""
                {"accountId":"abroad","amount":100,"currency":"BRL","toAmount":20,"toCurrency":"USD","type":"DEBIT","envelopeId":"groceries"},
                {"accountId":"card","amount":100,"currency":"BRL","toAmount":20,"toCurrency":"USD","type":"CREDIT"}""");
        // 10 EUR into a BRL account at 60 BRL: the converted amount
        postTransaction("""
                {"accountId":"food","amount":10,"currency":"EUR","toAmount":60,"toCurrency":"BRL","type":"DEBIT","envelopeId":"groceries"},
                {"accountId":"checking","amount":10,"currency":"EUR","toAmount":60,"toCurrency":"BRL","type":"CREDIT"}""");
        // 20 USD on a USD account, neither side in BRL: converted at the stored 5.0 rate
        postTransaction("""
                {"accountId":"abroad","amount":20,"currency":"USD","type":"DEBIT","envelopeId":"groceries"},
                {"accountId":"card","amount":20,"currency":"USD","type":"CREDIT"}""");

        var groceries = balanceOf("groceries");
        assertThat(groceries.get("currency")).isEqualTo("BRL");
        assertThat(amount(groceries.get("spent"))).isEqualByComparingTo("360.00");
        assertThat(amount(groceries.get("available"))).isEqualByComparingTo("140.00");
        assertThat(envelopeAmounts("groceries")).containsExactly(new BigDecimal("100.00"));

        var trip = balanceOf("trip");
        assertThat(trip.get("currency")).isEqualTo("USD");
        assertThat(amount(trip.get("spent"))).isEqualByComparingTo("0");
    }

    @Test
    void spendingWithNoRateIntoTheEnvelopeCurrency_isRejectedWithoutWriting() throws Exception {
        // EUR into a BRL envelope through a USD account: no EUR/BRL rate is stored
        // (and the provider token is blank in tests).
        mockMvc.perform(post("/v1/ledgers/main/transactions")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content(transactionBody("""
                                {"accountId":"abroad","amount":10,"currency":"EUR","toAmount":11,"toCurrency":"USD","type":"DEBIT","envelopeId":"groceries"},
                                {"accountId":"card","amount":10,"currency":"EUR","toAmount":11,"toCurrency":"USD","type":"CREDIT"}""")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].detail", containsString("envelope's currency BRL")));

        assertThat(jdbcClient.sql("SELECT COUNT(*) FROM transactions").query(Long.class).single()).isZero();
        assertThat(amount(balanceOf("groceries").get("spent"))).isEqualByComparingTo("0");
    }

    @Test
    void toBeBudgetedKeepsCurrenciesApart() throws Exception {
        postTransaction("""
                {"accountId":"checking","amount":1000,"currency":"BRL","type":"DEBIT"},
                {"accountId":"salary","amount":1000,"currency":"BRL","type":"CREDIT"}""");
        postTransaction("""
                {"accountId":"card","amount":200,"currency":"USD","type":"DEBIT"},
                {"accountId":"freelance","amount":200,"currency":"USD","type":"CREDIT"}""");

        String body = budget();

        // BRL: 1000 - 500 allocated to Groceries; USD: 200 - 30 allocated to Trip
        Map<String, Object> byCurrency = JsonPath.read(body, "$.data.attributes.toBeBudgetedByCurrency");
        assertThat(byCurrency.keySet()).containsExactly("BRL", "USD");
        assertThat(amount(byCurrency.get("BRL"))).isEqualByComparingTo("500.00");
        assertThat(amount(byCurrency.get("USD"))).isEqualByComparingTo("170.00");
        assertThat(amount(JsonPath.read(body, "$.data.attributes.toBeBudgeted"))).isEqualByComparingTo("500.00");
    }

    @Test
    void envelopeWithActivity_keepsItsCurrency() throws Exception {
        mockMvc.perform(put("/v1/ledgers/main/envelopes/groceries")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Groceries","type":"EXPENSE","currency":"USD","status":"ACTIVE"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].detail", containsString("Cannot change the currency")));

        assertThat(jdbcClient.sql("SELECT currency FROM envelopes WHERE id = 'groceries'")
                .query(String.class).single()).isEqualTo("BRL");
    }

    @Test
    void unusedEnvelope_canChangeCurrency() throws Exception {
        new DbFixtures(jdbcClient).insertEnvelope("spare", "ledger-1", "Spare", "BRL");

        mockMvc.perform(put("/v1/ledgers/main/envelopes/spare")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Spare","type":"EXPENSE","currency":"USD","status":"ACTIVE"}
                                """))
                .andExpect(status().isOk());

        assertThat(jdbcClient.sql("SELECT currency FROM envelopes WHERE id = 'spare'")
                .query(String.class).single()).isEqualTo("USD");
    }

    private void postTransaction(String entries) throws Exception {
        mockMvc.perform(post("/v1/ledgers/main/transactions")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content(transactionBody(entries)))
                .andExpect(status().isCreated());
    }

    private static String transactionBody(String entries) {
        return """
                {"date":"2026-03-11","description":"Test","entries":[
                %s
                ]}
                """.formatted(entries);
    }

    private String budget() throws Exception {
        return mockMvc.perform(get(BUDGET).with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private Map<String, Object> balanceOf(String envelopeId) throws Exception {
        List<Map<String, Object>> balances = JsonPath.read(budget(),
                "$.data.attributes.envelopeBalances[?(@.envelopeId == '" + envelopeId + "')]");
        assertThat(balances).hasSize(1);
        return balances.getFirst();
    }

    private List<BigDecimal> envelopeAmounts(String envelopeId) {
        return jdbcClient.sql("""
                        SELECT envelope_amount FROM transaction_entries
                        WHERE envelope_id = :id AND envelope_amount IS NOT NULL
                        """)
                .param("id", envelopeId)
                .query(BigDecimal.class)
                .list();
    }

    private static BigDecimal amount(Object json) {
        return new BigDecimal(json.toString());
    }
}
