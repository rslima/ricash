package com.rslima.ricash.ledgers.transactions;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

import java.util.List;

/** The distinct transaction descriptions of a ledger, for autocomplete; the id is the ledger's slug. */
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("transaction-descriptions")
public class TransactionDescriptionsResource extends RepresentationModel<TransactionDescriptionsResource> {
    @JsonApiId
    private String id;
    private List<String> descriptions;
}
