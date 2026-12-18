package com.rslima.ricash.users;

import java.util.Optional;

public interface UserRepository {
    Optional<User> findById(String id);

    User create(String id);

    /**
     * Deletes the user row; their manual exchange rates go with it. Their
     * ledgers must be deleted first. Does nothing when there is no row.
     */
    void delete(String id);

    /** Creates the user unless a row with that id already exists. */
    void createIfAbsent(String id);
}
