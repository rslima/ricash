package com.rslima.ricash.users;

import com.rslima.ricash.exceptions.ConflictException;

/**
 * The identity provider refused to link a sign-in method to the user, e.g.
 * because it already belongs to another account that has its own linked
 * sign-in methods.
 */
public class SignInMethodNotLinkableException extends ConflictException {
    public SignInMethodNotLinkableException() {
        super("This sign-in method cannot be linked to your account: it already has other sign-in methods "
                + "linked to it.");
    }
}
