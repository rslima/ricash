package com.rslima.ricash.users;

import com.rslima.ricash.web.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.EntityModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;

/**
 * The caller as the API sees them, so the frontend can hide what they may not
 * use (read from the token alone: nothing is looked up or provisioned), and
 * the deletion of their account.
 */
@RestController
@RequestMapping(value = "/v1/me", produces = JSON_API_VALUE)
@RequiredArgsConstructor
public class CurrentUserController {

    private final AuthenticatedUser authenticatedUser;
    private final UserService userService;

    @GetMapping
    public EntityModel<CurrentUserResource> me(JwtAuthenticationToken principal) {
        return EntityModel.of(new CurrentUserResource(
                authenticatedUser.userId(principal), authenticatedUser.isAdmin(principal)));
    }

    /**
     * Deletes the caller's account: every ledger, their manual exchange rates
     * and their sign-in identity. Other sign-in methods are other users.
     */
    @DeleteMapping
    public ResponseEntity<Void> delete(JwtAuthenticationToken principal) {
        userService.deleteUser(authenticatedUser.userId(principal));
        return ResponseEntity.noContent().build();
    }
}
