package com.rslima.ricash.users;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

/** JSON:API view of the caller, from their access token: who they are and what they may do. */
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("users")
public class CurrentUserResource extends RepresentationModel<CurrentUserResource> {
    @JsonApiId
    private String id;
    private boolean admin;
}
