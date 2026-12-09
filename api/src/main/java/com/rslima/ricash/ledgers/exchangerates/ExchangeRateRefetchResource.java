package com.rslima.ricash.ledgers.exchangerates;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

/** JSON:API view of one stored-rate re-fetch run; see {@link StoredRatesRefetch}. */
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("exchange-rate-refetches")
public class ExchangeRateRefetchResource extends RepresentationModel<ExchangeRateRefetchResource> {
    @JsonApiId
    private String id;
    private int pairs;
    private int changed;
    private int unchanged;
    private int unavailable;
}
