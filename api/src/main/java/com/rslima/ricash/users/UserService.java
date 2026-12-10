package com.rslima.ricash.users;

public interface UserService {

    /**
     * Deletes everything Ricash holds for the user (their ledgers with
     * everything in them, their manual exchange rates, their user row) and
     * then their sign-in identity at the identity provider. All or nothing: if
     * the identity provider fails, no data is deleted either.
     */
    void deleteUser(String userId);
}
