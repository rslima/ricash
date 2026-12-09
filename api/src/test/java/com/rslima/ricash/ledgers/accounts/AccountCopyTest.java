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
import java.util.Map;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Copying a ledger's account tree into another ledger, end to end: through
 * the accounts endpoint and through ledger creation. Cross-tenant cases live
 * in {@link AccountOwnershipTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class AccountCopyTest {

    private static final String OWNER = "user-a";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void setUp() {
        var fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(OWNER);
        fixtures.insertLedger("ledger-src", OWNER, "Household", "BRL");
        fixtures.insertLedger("ledger-dst", OWNER, "Next Year", "USD");

        fixtures.insertAccount("src-exp", "ledger-src", null, "Expenses", "BRL", "EXPENSE");
        fixtures.insertAccount("src-food", "ledger-src", "src-exp", "Food", "BRL", "EXPENSE");
        fixtures.insertAccount("src-bank", "ledger-src", null, "Bank", "Main checking", "EUR", "ASSET", "ACTIVE");
        fixtures.insertTransaction("tx-1", "ledger-src", "Groceries", LocalDate.of(2026, 3, 1));
        fixtures.insertEntry("tx-1", "src-food", "50.00", "DEBIT", "BRL");
        fixtures.insertEntry("tx-1", "src-bank", "50.00", "CREDIT", "BRL");

        // Already in the target: merged with the source's "Expenses", not duplicated.
        fixtures.insertAccount("dst-exp", "ledger-dst", null, "expenses", "USD", "EXPENSE");
    }

    @Test
    void copy_addsMissingAccountsUnderMatchingParents_withoutTransactions() throws Exception {
        mockMvc.perform(post("/v1/ledgers/next-year/accounts/copy")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"sourceLedgerSlug":"household"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[*].attributes.name", containsInAnyOrder("Food", "Bank")))
                .andExpect(jsonPath("$.data[*].attributes.balance", containsInAnyOrder(0, 0)));

        var food = account("ledger-dst", "Food");
        assertThat(food.get("parent_account_id")).isEqualTo("dst-exp");
        assertThat(food.get("type")).isEqualTo("EXPENSE");

        var bank = account("ledger-dst", "Bank");
        assertThat(bank.get("parent_account_id")).isNull();
        assertThat(bank.get("description")).isEqualTo("Main checking");
        assertThat(bank.get("currency")).isEqualTo("EUR");
        assertThat(bank.get("slug")).isEqualTo("bank");

        assertThat(count("SELECT COUNT(*) FROM accounts WHERE ledger_id = 'ledger-dst'")).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM transactions WHERE ledger_id = 'ledger-dst'")).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM account_balance_summary bs
                JOIN accounts a ON a.id = bs.account_id WHERE a.ledger_id = 'ledger-dst'
                """)).isZero();
        // The source is read, never written.
        assertThat(count("SELECT COUNT(*) FROM accounts WHERE ledger_id = 'ledger-src'")).isEqualTo(3);
    }

    @Test
    void copy_twice_addsNothingTheSecondTime() throws Exception {
        var request = post("/v1/ledgers/next-year/accounts/copy")
                .with(jwtFor(OWNER))
                .contentType("application/json")
                .accept(JSON_API_VALUE)
                .content("""
                        {"sourceLedgerSlug":"household"}
                        """);
        mockMvc.perform(request).andExpect(status().isOk());

        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        assertThat(count("SELECT COUNT(*) FROM accounts WHERE ledger_id = 'ledger-dst'")).isEqualTo(3);
    }

    @Test
    void copy_fromItself_isRejected() throws Exception {
        mockMvc.perform(post("/v1/ledgers/household/accounts/copy")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"sourceLedgerSlug":"household"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].detail", containsString("itself")));
    }

    @Test
    void copy_withoutSource_isRejected() throws Exception {
        mockMvc.perform(post("/v1/ledgers/next-year/accounts/copy")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createLedger_withCopyAccountsFrom_startsWithTheSourceTree() throws Exception {
        mockMvc.perform(post("/v1/ledgers")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Vacation","currency":"EUR","copyAccountsFrom":"household"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.attributes.slug").value("vacation"));

        var ledgerId = jdbcClient.sql("SELECT id FROM ledgers WHERE user_id = :user AND slug = 'vacation'")
                .param("user", OWNER).query(String.class).single();
        var expenses = account(ledgerId, "Expenses");
        var food = account(ledgerId, "Food");
        assertThat(expenses.get("parent_account_id")).isNull();
        assertThat(food.get("parent_account_id")).isEqualTo(expenses.get("id"));
        assertThat(count("SELECT COUNT(*) FROM accounts WHERE ledger_id = '" + ledgerId + "'")).isEqualTo(3);
    }

    private Map<String, Object> account(String ledgerId, String name) {
        return jdbcClient.sql("SELECT * FROM accounts WHERE ledger_id = :ledgerId AND name = :name")
                .param("ledgerId", ledgerId).param("name", name).query().singleRow();
    }

    private long count(String sql) {
        return jdbcClient.sql(sql).query(Long.class).single();
    }
}
