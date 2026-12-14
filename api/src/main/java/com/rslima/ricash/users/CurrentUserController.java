package com.rslima.ricash.users;

import com.rslima.ricash.configuration.JwtClaimProperties;
import com.rslima.ricash.web.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;

/**
 * The caller as the API sees them, so the frontend can hide what they may not
 * use (read from the token alone: nothing is looked up or provisioned), their
 * sign-in methods, and the deletion of their account.
 */
@RestController
@RequestMapping(value = "/v1/me", produces = JSON_API_VALUE)
@RequiredArgsConstructor
public class CurrentUserController {

    private final AuthenticatedUser authenticatedUser;
    private final UserService userService;
    private final JwtDecoder jwtDecoder;
    private final JwtClaimProperties jwtClaimProperties;
    private final Clock clock;

    /**
     * How recently the other sign-in must have happened: the link flow signs in
     * just before, so only a token issued moments ago is accepted. A token
     * taken from someone's browser earlier cannot tie their sign-in to another
     * account for good.
     */
    static final Duration LINK_TOKEN_MAX_AGE = Duration.ofMinutes(10);

    @GetMapping
    public EntityModel<CurrentUserResource> me(JwtAuthenticationToken principal) {
        return EntityModel.of(new CurrentUserResource(
                authenticatedUser.userId(principal), authenticatedUser.isAdmin(principal)));
    }

    /** The caller's sign-in methods; empty where the identity provider is not managed (development). */
    @GetMapping("/sign-in-methods")
    public CollectionModel<EntityModel<SignInMethodResource>> signInMethods(JwtAuthenticationToken principal) {
        final Map<String, Integer> seen = new HashMap<>();
        final List<EntityModel<SignInMethodResource>> methods = new ArrayList<>();
        for (var method : userService.signInMethods(authenticatedUser.userId(principal))) {
            final int occurrence = seen.merge(method.connection(), 1, Integer::sum);
            final var id = occurrence == 1 ? method.connection() : method.connection() + "-" + occurrence;
            methods.add(EntityModel.of(
                    new SignInMethodResource(id, method.provider(), method.connection(), method.social())));
        }
        return CollectionModel.of(methods);
    }

    /**
     * Links another sign-in method to the caller's account, proven by an
     * access token from signing in with it: from then on both reach this
     * account, and the other account's ledgers and manual exchange rates move
     * here (see {@link UserService#linkSignInMethod}).
     */
    @PostMapping("/sign-in-methods")
    public ResponseEntity<Void> linkSignInMethod(JwtAuthenticationToken principal,
                                                 @Valid @RequestBody LinkSignInMethodRequest request) {
        final Jwt other;
        try {
            // The same checks as the caller's own token: signature, issuer, audience, expiry.
            other = jwtDecoder.decode(request.accessToken());
        } catch (JwtException e) {
            throw new IllegalArgumentException(
                    "The other sign-in could not be verified (it may have expired); sign in with it again.");
        }
        final Instant issuedAt = other.getIssuedAt();
        if (issuedAt == null || issuedAt.isBefore(Instant.now(clock).minus(LINK_TOKEN_MAX_AGE))) {
            throw new IllegalArgumentException("The other sign-in is too old to link; sign in with it again.");
        }
        if (other.getSubject() == null || other.getSubject().isBlank()) {
            throw new IllegalArgumentException("The other sign-in has no subject and cannot be linked.");
        }
        userService.linkSignInMethod(authenticatedUser.userId(principal), other.getSubject(),
                other.getClaimAsString(jwtClaimProperties.legacyUserClaim()));
        return ResponseEntity.noContent().build();
    }

    /**
     * Deletes the caller's account: every ledger, their manual exchange rates
     * and their user at the identity provider, with every sign-in method
     * linked to it.
     */
    @DeleteMapping
    public ResponseEntity<Void> delete(JwtAuthenticationToken principal) {
        userService.deleteUser(authenticatedUser.userId(principal));
        return ResponseEntity.noContent().build();
    }
}
