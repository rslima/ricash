package com.rslima.ricash.web;

import com.rslima.ricash.configuration.SecurityConfiguration;
import com.rslima.ricash.ledgers.accounts.AccountController;
import com.rslima.ricash.ledgers.accounts.AccountMapperImpl;
import com.rslima.ricash.ledgers.accounts.AccountService;
import com.rslima.ricash.ledgers.accounts.BalanceSummary;
import com.rslima.ricash.ledgers.envelopes.BudgetController;
import com.rslima.ricash.ledgers.envelopes.EnvelopeBalance;
import com.rslima.ricash.ledgers.envelopes.EnvelopeMapperImpl;
import com.rslima.ricash.ledgers.envelopes.EnvelopeService;
import com.rslima.ricash.ledgers.transactions.MonthlyExpenseBreakdown;
import com.rslima.ricash.ledgers.transactions.MonthlyIncomeBreakdown;
import com.rslima.ricash.ledgers.transactions.MonthlyReport;
import com.rslima.ricash.ledgers.transactions.TransactionController;
import com.rslima.ricash.ledgers.transactions.TransactionMapperImpl;
import com.rslima.ricash.ledgers.transactions.TransactionService;
import com.rslima.ricash.testsupport.WebTestConfiguration;
import com.toedter.spring.hateoas.jsonapi.JsonApiMediaTypeConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.rslima.ricash.testsupport.WebTestConfiguration.jwtFor;
import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The report endpoints answer with JSON:API documents like the rest of the
 * API: one resource under {@code data}, its fields under {@code attributes}.
 * They used to send their plain DTOs under the JSON:API media type.
 */
@WebMvcTest(controllers = {AccountController.class, TransactionController.class, BudgetController.class})
@ImportAutoConfiguration(JsonApiMediaTypeConfiguration.class)
@Import({WebTestConfiguration.class, SecurityConfiguration.class,
        AccountMapperImpl.class, TransactionMapperImpl.class, EnvelopeMapperImpl.class})
class ReportDocumentsTest {

    private static final String USER = "user-1";
    private static final String LEDGER = "/v1/ledgers/main";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccountService accountService;
    @MockitoBean
    private TransactionService transactionService;
    @MockitoBean
    private EnvelopeService envelopeService;

    private ResultActions getDocument(String path) throws Exception {
        return mockMvc.perform(get(LEDGER + path).with(jwtFor(USER)).accept(JSON_API_VALUE))
                .andExpect(status().isOk())
                .andExpect(content().contentType(JSON_API_VALUE));
    }

    @Test
    void balanceSummary() throws Exception {
        when(accountService.getBalanceSummary(any(), any()))
                .thenReturn(new BalanceSummary(Map.of("BRL", new BigDecimal("1250.50"))));

        getDocument("/accounts/balance-summary")
                .andExpect(jsonPath("$.data.type", is("balance-summaries")))
                .andExpect(jsonPath("$.data.id", is("main")))
                .andExpect(jsonPath("$.data.attributes.balanceByCurrency.BRL", is(1250.50)))
                .andExpect(jsonPath("$.balanceByCurrency").doesNotExist());
    }

    @Test
    void monthlyReport() throws Exception {
        when(transactionService.getMonthlyReport(any(), any(), anyInt(), anyInt())).thenReturn(new MonthlyReport(
                2026, 3, Map.of("BRL", new BigDecimal("5000.00")), Map.of("BRL", new BigDecimal("1200.00"))));

        getDocument("/transactions/monthly-report?year=2026&month=3")
                .andExpect(jsonPath("$.data.type", is("monthly-reports")))
                .andExpect(jsonPath("$.data.id", is("2026-03")))
                .andExpect(jsonPath("$.data.attributes.year", is(2026)))
                .andExpect(jsonPath("$.data.attributes.month", is(3)))
                .andExpect(jsonPath("$.data.attributes.incomeByCurrency.BRL", is(5000.00)))
                .andExpect(jsonPath("$.data.attributes.expensesByCurrency.BRL", is(1200.00)));
    }

    @Test
    void monthlyExpenseBreakdown() throws Exception {
        when(transactionService.getMonthlyExpenseBreakdown(any(), any(), anyInt(), anyInt())).thenReturn(
                new MonthlyExpenseBreakdown(2026, 3, Map.of("acc-food", new BigDecimal("300.00"))));

        getDocument("/transactions/monthly-expense-breakdown?year=2026&month=3")
                .andExpect(jsonPath("$.data.type", is("monthly-expense-breakdowns")))
                .andExpect(jsonPath("$.data.id", is("2026-03")))
                .andExpect(jsonPath("$.data.attributes.expensesByAccountId.acc-food", is(300.00)));
    }

    @Test
    void monthlyIncomeBreakdown() throws Exception {
        when(transactionService.getMonthlyIncomeBreakdown(any(), any(), anyInt(), anyInt())).thenReturn(
                new MonthlyIncomeBreakdown(2026, 3, Map.of("acc-salary", new BigDecimal("5000.00"))));

        getDocument("/transactions/monthly-income-breakdown?year=2026&month=3")
                .andExpect(jsonPath("$.data.type", is("monthly-income-breakdowns")))
                .andExpect(jsonPath("$.data.id", is("2026-03")))
                .andExpect(jsonPath("$.data.attributes.incomeByAccountId.acc-salary", is(5000.00)));
    }

    @Test
    void transactionDescriptions() throws Exception {
        when(transactionService.getDistinctDescriptions(any(), any())).thenReturn(List.of("Groceries", "Salary"));

        getDocument("/transactions/descriptions")
                .andExpect(jsonPath("$.data.type", is("transaction-descriptions")))
                .andExpect(jsonPath("$.data.id", is("main")))
                .andExpect(jsonPath("$.data.attributes.descriptions", contains("Groceries", "Salary")));
    }

    @Test
    void budget() throws Exception {
        var toBeBudgeted = new LinkedHashMap<String, BigDecimal>();
        toBeBudgeted.put("BRL", new BigDecimal("500.00"));
        toBeBudgeted.put("USD", new BigDecimal("20.00"));
        when(envelopeService.getToBeBudgeted(any(), any(), anyInt(), anyInt())).thenReturn(toBeBudgeted);
        when(envelopeService.getBudgetSummary(any(), any(), anyInt(), anyInt())).thenReturn(List.of(
                new EnvelopeBalance("env-food", "BRL", 2026, 3, new BigDecimal("10.00"), new BigDecimal("400.00"),
                        new BigDecimal("150.00"), new BigDecimal("260.00"))));

        getDocument("/budget?year=2026&month=3")
                .andExpect(jsonPath("$.data.type", is("budget-summaries")))
                .andExpect(jsonPath("$.data.id", is("2026-03")))
                .andExpect(jsonPath("$.data.attributes.periodYear", is(2026)))
                .andExpect(jsonPath("$.data.attributes.toBeBudgeted", is(500.00)))
                .andExpect(jsonPath("$.data.attributes.toBeBudgetedByCurrency.USD", is(20.00)))
                .andExpect(jsonPath("$.data.attributes.envelopeBalances[0].envelopeId", is("env-food")))
                .andExpect(jsonPath("$.data.attributes.envelopeBalances[0].currency", is("BRL")))
                .andExpect(jsonPath("$.data.attributes.envelopeBalances[0].available", is(260.00)));
    }

    @Test
    void envelopeMappings() throws Exception {
        when(envelopeService.getAllEnvelopeMappings(any(), any())).thenReturn(Map.of("acc-food", "env-food"));

        getDocument("/envelope-mappings")
                .andExpect(jsonPath("$.data.type", is("envelope-mappings")))
                .andExpect(jsonPath("$.data.id", is("main")))
                .andExpect(jsonPath("$.data.attributes.envelopeIdByAccountId.acc-food", is("env-food")));
    }
}
