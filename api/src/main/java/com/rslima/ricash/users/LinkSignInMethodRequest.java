package com.rslima.ricash.users;

import jakarta.validation.constraints.NotBlank;

/**
 * Proof that the caller also controls another sign-in method: an access token
 * they just got by signing in with it. Never logged.
 *
 * @param accessToken the other sign-in's access token, for this API
 */
public record LinkSignInMethodRequest(@NotBlank String accessToken) {

    @Override
    public String toString() {
        return "LinkSignInMethodRequest[accessToken=<redacted>]";
    }
}
