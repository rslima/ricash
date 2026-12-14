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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Deactivating an account (a closed bank account, a paid-off card): allowed
 * whatever its balance, which keeps counting; an update without a status
 * keeps the current one.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class AccountStatusTest {

    private static final String USER = "user-a";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void setUp() {
        var fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(USER);
        fixtures.insertLedger("ledger-a", USER, "Main", "BRL");
        fixtures.insertAccount("card", "ledger-a", null, "Card", "BRL", "LIABILITY");
        fixtures.insertAccount("groceries", "ledger-a", null, "Groceries", "BRL", "EXPENSE");
        fixtures.insertTransaction("tx", "ledger-a", "Market", LocalDate.of(2026, 3, 2));
        fixtures.insertEntry("tx", "groceries", "120.00", "DEBIT", "BRL");
        fixtures.insertEntry("tx", "card", "120.00", "CREDIT", "BRL");
    }

    private ResultActions updateCard(String statusJson) throws Exception {
        return mockMvc.perform(put("/v1/ledgers/main/accounts/card")
                .with(jwtFor(USER))
                .contentType("application/json")
                .accept(JSON_API_VALUE)
                .content("""
                        {"name":"Card","type":"LIABILITY","currency":"BRL"%s}
                        """.formatted(statusJson)));
    }

    @Test
    void deactivating_anAccountWithABalance_keepsItsBalance() throws Exception {
        updateCard(",\"status\":\"INACTIVE\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.attributes.status", is("INACTIVE")));

        mockMvc.perform(get("/v1/ledgers/main/accounts/card").with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.attributes.status", is("INACTIVE")))
                .andExpect(jsonPath("$.data.attributes.balance", is(120.0)));
    }

    @Test
    void updatingWithoutAStatus_keepsTheCurrentOne() throws Exception {
        updateCard(",\"status\":\"INACTIVE\"").andExpect(status().isOk());

        updateCard("").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.attributes.status", is("INACTIVE")));

        updateCard(",\"status\":\"ACTIVE\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.attributes.status", is("ACTIVE")));
    }

    @Test
    void anUnknownStatus_is400() throws Exception {
        updateCard(",\"status\":\"CLOSED\"").andExpect(status().isBadRequest());
    }
}
