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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Credit entries tagged with an envelope count toward it by its type (V19): a
 * refund lowers an expense envelope's spending, and an income envelope
 * receives the income credited to it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class EnvelopeCreditsTest {

    private static final String USER = "user-1";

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

        fixtures.insertEnvelope("groceries", "ledger-1", "Groceries", "BRL");
        fixtures.insertEnvelope("pay", "ledger-1", "Pay", "BRL", "INCOME");
        fixtures.insertEnvelopeAllocation("groceries", 2026, 3, "500.00");
        fixtures.insertEnvelopeAllocation("pay", 2026, 3, "1200.00");

        fixtures.insertProviderExchangeRate("usd-brl", "USD", "BRL", "5.000000", LocalDate.of(2026, 3, 1));
    }

    @Test
    void refundLowersAnExpenseEnvelopesSpending() throws Exception {
        postTransaction("""
                {"accountId":"food","amount":100,"currency":"BRL","type":"DEBIT","envelopeId":"groceries"},
                {"accountId":"checking","amount":100,"currency":"BRL","type":"CREDIT"}""");
        postTransaction("""
                {"accountId":"checking","amount":30,"currency":"BRL","type":"DEBIT"},
                {"accountId":"food","amount":30,"currency":"BRL","type":"CREDIT","envelopeId":"groceries"}""");
        // 10 USD refunded to the USD card: converted to the envelope's BRL at 5.0
        postTransaction("""
                {"accountId":"card","amount":10,"currency":"USD","type":"DEBIT"},
                {"accountId":"abroad","amount":10,"currency":"USD","type":"CREDIT","envelopeId":"groceries"}""");

        var groceries = balanceOf("groceries");
        // 100 - 30 - 50
        assertThat(amount(groceries.get("spent"))).isEqualByComparingTo("20.00");
        assertThat(amount(groceries.get("available"))).isEqualByComparingTo("480.00");
    }

    @Test
    void incomeEnvelopeReceivesTheIncomeCreditedToIt() throws Exception {
        postTransaction("""
                {"accountId":"checking","amount":1000,"currency":"BRL","type":"DEBIT"},
                {"accountId":"salary","amount":1000,"currency":"BRL","type":"CREDIT","envelopeId":"pay"}""");

        var pay = balanceOf("pay");
        // "spent" is what the Budget page shows as Received for an income envelope
        assertThat(amount(pay.get("spent"))).isEqualByComparingTo("1000.00");
        assertThat(amount(pay.get("available"))).isEqualByComparingTo("200.00");
    }

    private void postTransaction(String entries) throws Exception {
        mockMvc.perform(post("/v1/ledgers/main/transactions")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"date":"2026-03-11","description":"Test","entries":[
                                %s
                                ]}
                                """.formatted(entries)))
                .andExpect(status().isCreated());
    }

    private Map<String, Object> balanceOf(String envelopeId) throws Exception {
        String body = mockMvc.perform(get("/v1/ledgers/main/budget?year=2026&month=3")
                        .with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> balances = JsonPath.read(body,
                "$.data.attributes.envelopeBalances[?(@.envelopeId == '" + envelopeId + "')]");
        assertThat(balances).hasSize(1);
        return balances.getFirst();
    }

    private static BigDecimal amount(Object json) {
        return new BigDecimal(json.toString());
    }
}
