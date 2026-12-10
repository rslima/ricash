package com.rslima.ricash.ledgers.envelopes;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BudgetSummaryResource {
    private String id;
    private int periodYear;
    private int periodMonth;
    /** To be budgeted in the ledger's currency (the first entry of {@link #toBeBudgetedByCurrency}). */
    private BigDecimal toBeBudgeted;
    /** To be budgeted per currency: the ledger's first, then every other currency with income or allocations. */
    private Map<String, BigDecimal> toBeBudgetedByCurrency;
    private List<EnvelopeBalanceResource> envelopeBalances;
}
