package com.rslima.ricash.users;

import java.util.List;

/** The sign-in identities the identity provider holds for Ricash users. */
public interface IdentityProviderUsers {

    /**
     * Deletes the identity whose token subject is {@code subject}. Succeeds
     * when it is already gone.
     *
     * @throws IdentityProviderException when the identity provider could not be reached or refused
     */
    void delete(String subject);

    /**
     * Links the identity {@code otherSubject} to the user {@code subject}: from
     * then on, signing in with either gives a token whose subject is
     * {@code subject}, and the other user no longer exists on its own.
     *
     * @throws SignInMethodNotLinkableException when the identity provider refuses this link
     * @throws IdentityProviderException when the identity provider could not be reached or failed
     */
    void link(String subject, String otherSubject);

    /**
     * The sign-in methods of the user {@code subject}: the identity they signed
     * up with and every one linked to it. Empty when unknown.
     *
     * @throws IdentityProviderException when the identity provider could not be reached or refused
     */
    List<SignInMethod> signInMethods(String subject);
}
