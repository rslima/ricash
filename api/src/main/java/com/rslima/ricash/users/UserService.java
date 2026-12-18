package com.rslima.ricash.users;

import java.util.List;

public interface UserService {

    /**
     * Deletes everything Ricash holds for the user (their ledgers with
     * everything in them, their manual exchange rates, their user row) and
     * then their sign-in identity at the identity provider. All or nothing: if
     * the identity provider fails, no data is deleted either.
     */
    void deleteUser(String userId);

    /**
     * Links the sign-in method whose token subject is {@code otherSubject} to
     * the user {@code userId}, who keeps their id. The other user's data comes
     * along: their ledgers (with a numbered slug where {@code userId} already
     * uses theirs) and manual exchange rates (where both have one for the same
     * pair and day, {@code userId}'s stays). Then the other user's row goes
     * and, last, the identity provider links the two. All or nothing.
     *
     * @throws IllegalArgumentException when both are the same user
     * @throws SignInMethodNotLinkableException when the identity provider refuses the link
     */
    void linkSignInMethod(String userId, String otherSubject);

    /** The user's sign-in methods, as the identity provider knows them; empty when it is not managed. */
    List<SignInMethod> signInMethods(String userId);
}
