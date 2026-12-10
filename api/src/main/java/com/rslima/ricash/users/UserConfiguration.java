package com.rslima.ricash.users;

import com.rslima.ricash.sql.SqlFiles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration
public class UserConfiguration {

    @Bean
    public UserRepository userRepository(JdbcClient client, SqlFiles sqlFiles) {
        return new UserJdbcRepository(client, sqlFiles);
    }

    @Bean
    public LegacyUserLinker legacyUserLinker(UserRepository userRepository) {
        return new LegacyUserLinker(userRepository);
    }
}
