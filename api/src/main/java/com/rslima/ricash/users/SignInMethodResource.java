package com.rslima.ricash.users;

import com.toedter.spring.hateoas.jsonapi.JsonApiId;
import com.toedter.spring.hateoas.jsonapi.JsonApiTypeForClass;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.hateoas.RepresentationModel;

/**
 * JSON:API view of one of the caller's sign-in methods. The id is the
 * connection's name, numbered from the second identity on the same connection
 * (two linked Google accounts), never the identity provider's user id.
 */
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@JsonApiTypeForClass("sign-in-methods")
public class SignInMethodResource extends RepresentationModel<SignInMethodResource> {
    @JsonApiId
    private String id;
    private String provider;
    private String connection;
    private boolean social;
}
