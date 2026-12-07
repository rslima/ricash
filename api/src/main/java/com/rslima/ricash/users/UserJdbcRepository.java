package com.rslima.ricash.users;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Optional;

@RequiredArgsConstructor
public class UserJdbcRepository implements UserRepository {
    private static final String FIND_BY_ID = SqlFiles.load("users/find-by-id.sql");
    private static final String CREATE = SqlFiles.load("users/create.sql");

    private final JdbcClient jdbcClient;

    @Override
    public Optional<User> findById(String id) {
        return jdbcClient.sql(FIND_BY_ID)
                .param("id", id)
                .query((rs, rowNum) -> new User(rs.getString("id")))
                .optional();
    }

    @Override
    public User create(String id) {
        jdbcClient.sql(CREATE)
                .param("id", id)
                .update();
        return new User(id);
    }
}
