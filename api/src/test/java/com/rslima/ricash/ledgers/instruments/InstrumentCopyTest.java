package com.rslima.ricash.ledgers.instruments;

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
import java.util.List;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Copying a ledger's instruments, with their price history, into another
 * ledger. Cross-tenant cases live in {@link InstrumentOwnershipTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class InstrumentCopyTest {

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
        fixtures.insertLedger("ledger-dst", OWNER, "Next Year", "BRL");

        fixtures.insertInstrument("src-petr", "ledger-src", "PETR4", "Petrobras PN", "STOCK", "BRL",
                "BRPETRACNPR6", "ACTIVE");
        fixtures.insertInstrumentPrice("src-petr-1", "src-petr", "37.10", LocalDate.of(2026, 1, 2));
        fixtures.insertInstrumentPrice("src-petr-2", "src-petr", "37.80", LocalDate.of(2026, 1, 5));
        fixtures.insertInstrument("src-vale", "ledger-src", "VALE3", "Vale ON", "STOCK", "BRL");
        fixtures.insertInstrumentPrice("src-vale-1", "src-vale", "61.00", LocalDate.of(2026, 1, 5));

        // Already in the target with its own price: kept, not overwritten.
        fixtures.insertInstrument("dst-vale", "ledger-dst", "VALE3", "Vale ON", "STOCK", "BRL");
        fixtures.insertInstrumentPrice("dst-vale-1", "dst-vale", "59.50", LocalDate.of(2026, 1, 5));
    }

    @Test
    void copy_addsMissingInstrumentsWithTheirPrices() throws Exception {
        mockMvc.perform(post("/v1/ledgers/next-year/instruments/copy")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"sourceLedgerSlug":"household"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].attributes.symbol").value("PETR4"))
                .andExpect(jsonPath("$.data[0].attributes.isin").value("BRPETRACNPR6"));

        var petr = instrumentId("ledger-dst", "PETR4");
        assertThat(prices(petr)).containsExactly("2026-01-02 37.100000", "2026-01-05 37.800000");
        assertThat(prices("dst-vale")).containsExactly("2026-01-05 59.500000");
        // The source is read, never written.
        assertThat(prices("src-petr")).hasSize(2);
    }

    @Test
    void copy_fromItself_isRejected() throws Exception {
        mockMvc.perform(post("/v1/ledgers/household/instruments/copy")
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
    void createLedger_withCopyInstrumentsFrom_startsWithInstrumentsAndPrices() throws Exception {
        mockMvc.perform(post("/v1/ledgers")
                        .with(jwtFor(OWNER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"name":"Vacation","currency":"BRL","copyInstrumentsFrom":"household"}
                                """))
                .andExpect(status().isCreated());

        var ledgerId = jdbcClient.sql("SELECT id FROM ledgers WHERE user_id = :user AND slug = 'vacation'")
                .param("user", OWNER).query(String.class).single();
        assertThat(prices(instrumentId(ledgerId, "PETR4"))).hasSize(2);
        assertThat(prices(instrumentId(ledgerId, "VALE3"))).containsExactly("2026-01-05 61.000000");
    }

    private String instrumentId(String ledgerId, String symbol) {
        return jdbcClient.sql("SELECT id FROM instruments WHERE ledger_id = :ledgerId AND symbol = :symbol")
                .param("ledgerId", ledgerId).param("symbol", symbol).query(String.class).single();
    }

    private List<String> prices(String instrumentId) {
        return jdbcClient.sql("""
                        SELECT effective_date::text || ' ' || price::text FROM instrument_prices
                        WHERE instrument_id = :id ORDER BY effective_date
                        """)
                .param("id", instrumentId).query(String.class).list();
    }
}
