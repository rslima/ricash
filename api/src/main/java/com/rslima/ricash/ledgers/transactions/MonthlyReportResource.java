package com.rslima.ricash.ledgers.transactions;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

import java.math.BigDecimal;
import java.util.Map;

@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("monthly-reports")
public class MonthlyReportResource extends RepresentationModel<MonthlyReportResource> {
    @JsonApiId
    private String id;
    private int year;
    private int month;
    private Map<String, BigDecimal> incomeByCurrency;
    private Map<String, BigDecimal> expensesByCurrency;
}
