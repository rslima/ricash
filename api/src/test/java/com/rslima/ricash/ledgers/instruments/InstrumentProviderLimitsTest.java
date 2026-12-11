package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.TestRicashApplication;
import com.rslima.ricash.configuration.InstrumentPriceProviderProperties;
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

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What a user can make the daily price refresh fetch from EODHD: only ISINs
 * (format and check digit), and at most {@code listings-per-user} distinct
 * ISIN/currency listings across all their ledgers.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRicashApplication.class)
@Transactional
class InstrumentProviderLimitsTest {

    private static final String USER = "user-a";
    private static final String OTHER_USER = "user-b";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private InstrumentPriceProviderProperties properties;

    private DbFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new DbFixtures(jdbcClient);
        fixtures.cleanAll();
        fixtures.insertUser(USER);
        fixtures.insertUser(OTHER_USER);
        fixtures.insertLedger("ledger-a", USER, "A Main", "USD");
        fixtures.insertLedger("ledger-a2", USER, "A Second", "USD");
        fixtures.insertLedger("ledger-b", OTHER_USER, "B Main", "USD");
    }

    private ResultActions create(String ledgerSlug, String symbol, String isinJson) throws Exception {
        return mockMvc.perform(post("/v1/ledgers/" + ledgerSlug + "/instruments")
                .with(jwtFor(USER))
                .contentType("application/json")
                .accept(JSON_API_VALUE)
                .content("""
                        {"symbol":"%s","name":"Name","type":"STOCK","currency":"USD","isin":%s}
                        """.formatted(symbol, isinJson)));
    }

    private long instrumentsOfUser() {
        return jdbcClient.sql("""
                        SELECT COUNT(*) FROM instruments i JOIN ledgers l ON l.id = i.ledger_id WHERE l.user_id = :userId
                        """)
                .param("userId", USER)
                .query(Long.class)
                .single();
    }

    /** Fills the user's limit: the first listing is Apple's, in the second ledger. */
    private void givenTheUserIsAtTheLimit() {
        fixtures.insertInstrument("apple", "ledger-a2", "AAPL", "Apple", "STOCK", "USD", "US0378331005", "ACTIVE");
        for (int i = 1; i < properties.listingsPerUser(); i++) {
            fixtures.insertInstrument("filler-" + i, "ledger-a2", "F" + i, "Filler", "STOCK", "USD",
                    "XX%010d".formatted(i), "ACTIVE");
        }
        // Inactive, and another user's: neither counts.
        fixtures.insertInstrument("inactive", "ledger-a2", "OLD", "Old", "STOCK", "USD", "DE0005140008", "INACTIVE");
        fixtures.insertInstrument("theirs", "ledger-b", "MSFT", "Microsoft", "STOCK", "USD", "US5949181045", "ACTIVE");
    }

    @Test
    void create_withTextThatIsNotAnIsin_is400_andStoresNothing() throws Exception {
        create("a-main", "AAPL", "\"US0378331006\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].source.pointer", is("/data/attributes/isin")))
                .andExpect(jsonPath("$.errors[0].detail", containsString("check digit")));

        assertThat(instrumentsOfUser()).isZero();
    }

    @Test
    void update_withTextThatIsNotAnIsin_is400() throws Exception {
        fixtures.insertInstrument("apple", "ledger-a", "AAPL", "Apple", "STOCK", "USD");

        mockMvc.perform(put("/v1/ledgers/a-main/instruments/apple")
                        .with(jwtFor(USER))
                        .contentType("application/json")
                        .accept(JSON_API_VALUE)
                        .content("""
                                {"symbol":"AAPL","name":"Apple","type":"STOCK","currency":"USD",
                                 "isin":"APPLE-INC","status":"ACTIVE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].source.pointer", is("/data/attributes/isin")));
    }

    @Test
    void create_storesTheIsinNormalized() throws Exception {
        create("a-main", "AAPL", "\" us0378331005 \"")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.attributes.isin", is("US0378331005")));
    }

    @Test
    void create_aNewListingAtTheLimit_is409_andStoresNothing() throws Exception {
        givenTheUserIsAtTheLimit();
        long before = instrumentsOfUser();

        create("a-main", "PETR4", "\"BRPETRACNPR6\"")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].detail",
                        containsString("already fetch prices for " + properties.listingsPerUser() + " ISINs")));

        assertThat(instrumentsOfUser()).isEqualTo(before);
    }

    @Test
    void atTheLimit_aListingTheUserAlreadyFetches_orNoIsin_isStillAllowed() throws Exception {
        givenTheUserIsAtTheLimit();

        create("a-main", "AAPL", "\"US0378331005\"").andExpect(status().isCreated());
        create("a-main", "PETR4", "null").andExpect(status().isCreated());
    }
}
