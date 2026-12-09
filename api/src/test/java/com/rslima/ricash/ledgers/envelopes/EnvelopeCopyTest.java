package com.rslima.ricash.ledgers.envelopes;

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
 * Copying a ledger's envelopes into another ledger, end to end: the envelope
 * tree, the account links re-created by account tree path, and no
 * allocations. Cross-tenant cases live in {@link EnvelopeOwnershipTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class EnvelopeCopyTest {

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
        fixtures.insertLedger("ledger-src", OWNER, "Household", "USD");
        fixtures.insertLedger("ledger-dst", OWNER, "Next Year", "USD");

        fixtures.insertAccount("src-exp", "ledger-src", null, "Expenses", "USD", "EXPENSE");
        fixtures.insertAccount("src-groc", "ledger-src", "src-exp", "Groceries", "USD", "EXPENSE");
        fixtures.insertAccount("src-salary", "ledger-src", null, "Salary", "USD", "INCOME");

        fixtures.insertEnvelope("src-env-food", "ledger-src", "Food", "USD");
        fixtures.insertEnvelope("src-env-groc", "ledger-src", "Groceries", "USD");
        fixtures.insertEnvelope("src-env-pay", "ledger-src", "Paycheck", "USD");
        jdbcClient.sql("UPDATE envelopes SET parent_envelope_id = 'src-env-food' WHERE id = 'src-env-groc'").update();
        fixtures.insertEnvelopeAccountMapping("src-env-groc", "src-groc");
        fixtures.insertEnvelopeAccountMapping("src-env-pay", "src-salary");
        fixtures.insertEnvelopeAllocation("src-env-groc", 2026, 3, "200.00");

        // The target has the groceries account (same path) but no salary account.
        fixtures.insertAccount("dst-exp", "ledger-dst", null, "Expenses", "USD", "EXPENSE");
        fixtures.insertAccount("dst-groc", "ledger-dst", "dst-exp", "Groceries", "USD", "EXPENSE");
    }

    @Test
    void copy_recreatesTreeAndLinksAccountsAtTheSamePath_withoutAllocations() throws Exception {
        mockMvc.perform(post("/v1/ledgers/next-year/envelopes/copy")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"sourceLedgerSlug":"household"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.data[*].attributes.name", containsInAnyOrder("Food", "Groceries", "Paycheck")));

        var food = envelopeId("ledger-dst", "Food");
        var groceries = envelopeId("ledger-dst", "Groceries");
        assertThat(parent(groceries)).isEqualTo(food);
        assertThat(mappedEnvelope("dst-groc")).isEqualTo(groceries);
        assertThat(count("""
                SELECT COUNT(*) FROM envelope_account_mappings m
                JOIN envelopes e ON e.id = m.envelope_id WHERE e.ledger_id = 'ledger-dst'
                """)).isEqualTo(1);
        assertThat(count("""
                SELECT COUNT(*) FROM envelope_allocations a
                JOIN envelopes e ON e.id = a.envelope_id WHERE e.ledger_id = 'ledger-dst'
                """)).isZero();
        // The source is read, never written.
        assertThat(mappedEnvelope("src-groc")).isEqualTo("src-env-groc");
        assertThat(count("SELECT COUNT(*) FROM envelopes WHERE ledger_id = 'ledger-src'")).isEqualTo(3);
    }

    @Test
    void copy_twice_addsNothing_andKeepsExistingLinks() throws Exception {
        var request = post("/v1/ledgers/next-year/envelopes/copy")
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

        assertThat(count("SELECT COUNT(*) FROM envelopes WHERE ledger_id = 'ledger-dst'")).isEqualTo(3);
        assertThat(mappedEnvelope("dst-groc")).isEqualTo(envelopeId("ledger-dst", "Groceries"));
    }

    @Test
    void copy_fromItself_isRejected() throws Exception {
        mockMvc.perform(post("/v1/ledgers/household/envelopes/copy")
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
    void createLedger_copyingAccountsAndEnvelopes_linksTheCopiedAccounts() throws Exception {
        mockMvc.perform(post("/v1/ledgers")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Vacation","currency":"USD",
                                 "copyAccountsFrom":"household","copyEnvelopesFrom":"household"}
                                """))
                .andExpect(status().isCreated());

        var ledgerId = jdbcClient.sql("SELECT id FROM ledgers WHERE user_id = :user AND slug = 'vacation'")
                .param("user", OWNER).query(String.class).single();
        assertThat(mappedEnvelope(accountId(ledgerId, "Groceries"))).isEqualTo(envelopeId(ledgerId, "Groceries"));
        assertThat(mappedEnvelope(accountId(ledgerId, "Salary"))).isEqualTo(envelopeId(ledgerId, "Paycheck"));
    }

    private String envelopeId(String ledgerId, String name) {
        return jdbcClient.sql("SELECT id FROM envelopes WHERE ledger_id = :ledgerId AND name = :name")
                .param("ledgerId", ledgerId).param("name", name).query(String.class).single();
    }

    private String accountId(String ledgerId, String name) {
        return jdbcClient.sql("SELECT id FROM accounts WHERE ledger_id = :ledgerId AND name = :name")
                .param("ledgerId", ledgerId).param("name", name).query(String.class).single();
    }

    private String parent(String envelopeId) {
        return jdbcClient.sql("SELECT parent_envelope_id FROM envelopes WHERE id = :id")
                .param("id", envelopeId).query(String.class).optional().orElse(null);
    }

    private String mappedEnvelope(String accountId) {
        return jdbcClient.sql("SELECT envelope_id FROM envelope_account_mappings WHERE account_id = :id")
                .param("id", accountId).query(String.class).optional().orElse(null);
    }

    private long count(String sql) {
        return jdbcClient.sql(sql).query(Long.class).single();
    }
}
