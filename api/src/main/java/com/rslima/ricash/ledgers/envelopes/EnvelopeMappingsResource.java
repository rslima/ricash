package com.rslima.ricash.ledgers.envelopes;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

import java.util.Map;

/** Which envelope each mapped account of a ledger belongs to; the id is the ledger's slug. */
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("envelope-mappings")
public class EnvelopeMappingsResource extends RepresentationModel<EnvelopeMappingsResource> {
    @JsonApiId
    private String id;
    private Map<String, String> envelopeIdByAccountId;
}
