package com.rslima.ricash.ledgers.exchangerates;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

/** JSON:API view of a directed currency pair with stored rates; the id is "FROM-TO". */
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("currency-pairs")
public class CurrencyPairResource extends RepresentationModel<CurrencyPairResource> {
    @JsonApiId
    private String id;
    private String fromCurrency;
    private String toCurrency;

    static CurrencyPairResource of(CurrencyPair pair) {
        return new CurrencyPairResource(pair.fromCurrency() + "-" + pair.toCurrency(),
                pair.fromCurrency(), pair.toCurrency());
    }
}
