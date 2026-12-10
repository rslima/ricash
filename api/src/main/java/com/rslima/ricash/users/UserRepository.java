package com.rslima.ricash.users;

import java.util.Optional;

public interface UserRepository {
    Optional<User> findById(String id);

    User create(String id);

    /** Creates the user unless a row with that id already exists. */
    void createIfAbsent(String id);
}
