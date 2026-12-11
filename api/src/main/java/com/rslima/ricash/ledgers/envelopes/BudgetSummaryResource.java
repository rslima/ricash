package com.rslima.ricash.ledgers.envelopes;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("budget-summaries")
public class BudgetSummaryResource extends RepresentationModel<BudgetSummaryResource> {
    @JsonApiId
    private String id;
    private int periodYear;
    private int periodMonth;
    /** To be budgeted in the ledger's currency (the first entry of {@link #toBeBudgetedByCurrency}). */
    private BigDecimal toBeBudgeted;
    /** To be budgeted per currency: the ledger's first, then every other currency with income or allocations. */
    private Map<String, BigDecimal> toBeBudgetedByCurrency;
    private List<EnvelopeBalanceResource> envelopeBalances;
}
