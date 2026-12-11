package com.rslima.ricash.ledgers.accounts;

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
@JsonApiTypeForClass("balance-summaries")
public class BalanceSummaryResource extends RepresentationModel<BalanceSummaryResource> {
    @JsonApiId
    private String id;
    private Map<String, BigDecimal> balanceByCurrency;
}
