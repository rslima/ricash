package com.rslima.ricash.users;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Optional;

@RequiredArgsConstructor
public class UserJdbcRepository implements UserRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    @Override
    public Optional<User> findById(String id) {
        return jdbcClient.sql(sqlFiles.load("users/find-by-id.sql"))
                .param("id", id)
                .query((rs, rowNum) -> new User(rs.getString("id")))
                .optional();
    }

    @Override
    public User create(String id) {
        jdbcClient.sql(sqlFiles.load("users/create.sql"))
                .param("id", id)
                .update();
        return new User(id);
    }

    @Override
    public int relink(String legacyId, String subject) {
        return jdbcClient.sql(sqlFiles.load("users/relink.sql"))
                .param("legacyId", legacyId)
                .param("subject", subject)
                .update();
    }

    @Override
    public void delete(String id) {
        jdbcClient.sql(sqlFiles.load("users/delete.sql"))
                .param("id", id)
                .update();
    }

    @Override
    public void createIfAbsent(String id) {
        jdbcClient.sql(sqlFiles.load("users/create-if-absent.sql"))
                .param("id", id)
                .update();
    }
}
