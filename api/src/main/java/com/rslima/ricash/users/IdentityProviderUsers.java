package com.rslima.ricash.users;

/** The sign-in identities the identity provider holds for Ricash users. */
public interface IdentityProviderUsers {

    /**
     * Deletes the identity whose token subject is {@code subject}. Succeeds
     * when it is already gone.
     *
     * @throws IdentityProviderException when the identity provider could not be reached or refused
     */
    void delete(String subject);
}
