package com.rslima.ricash.users;

/**
 * The identity provider failed a request. The message names only the status
 * or the exception type, and the cause is deliberately not attached: client
 * exception messages repeat the request URL, which carries the user's subject.
 */
public class IdentityProviderException extends RuntimeException {

    public IdentityProviderException(String message) {
        super(message);
    }
}
