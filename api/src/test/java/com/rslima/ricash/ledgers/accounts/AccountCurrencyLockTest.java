package com.rslima.ricash.ledgers.accounts;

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

import java.time.LocalDate;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An account's entries are converted into its currency, and its balance and
 * monthly summaries are kept in it: once it has entries, its currency stays.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class AccountCurrencyLockTest {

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
        fixtures.insertLedger("ledger-1", USER, "Main", "USD");
        fixtures.insertAccount("checking", "ledger-1", null, "Checking", "USD", "ASSET");
        fixtures.insertAccount("salary", "ledger-1", null, "Salary", "USD", "INCOME");
        fixtures.insertAccount("spare", "ledger-1", null, "Spare", "USD", "ASSET");
        fixtures.insertTransaction("t1", "ledger-1", "Salary", LocalDate.of(2026, 3, 5));
        fixtures.insertEntry("t1", "checking", "1000.00", "DEBIT", "USD");
        fixtures.insertEntry("t1", "salary", "1000.00", "CREDIT", "USD");
    }

    @Test
    void accountWithTransactions_keepsItsCurrency() throws Exception {
        mockMvc.perform(put("/v1/ledgers/main/accounts/checking")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Checking","type":"ASSET","currency":"BRL"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].detail", containsString("Cannot change the currency")));

        assertThat(currency("checking")).isEqualTo("USD");
        assertThat(jdbcClient.sql("""
                        SELECT currency, debit_total FROM account_balance_summary WHERE account_id = 'checking'
                        """)
                .query((rs, n) -> rs.getString("currency") + " " + rs.getBigDecimal("debit_total"))
                .list()).containsExactly("USD 1000.00");
    }

    @Test
    void accountWithTransactions_canStillBeRenamed() throws Exception {
        mockMvc.perform(put("/v1/ledgers/main/accounts/checking")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Main checking","type":"ASSET","currency":"USD"}
                                """))
                .andExpect(status().isOk());

        assertThat(jdbcClient.sql("SELECT name FROM accounts WHERE id = 'checking'")
                .query(String.class).single()).isEqualTo("Main checking");
    }

    @Test
    void unusedAccount_canChangeCurrency() throws Exception {
        mockMvc.perform(put("/v1/ledgers/main/accounts/spare")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Spare","type":"ASSET","currency":"BRL"}
                                """))
                .andExpect(status().isOk());

        assertThat(currency("spare")).isEqualTo("BRL");
    }

    private String currency(String accountId) {
        return jdbcClient.sql("SELECT currency FROM accounts WHERE id = :id")
                .param("id", accountId).query(String.class).single();
    }
}
