package com.rslima.ricash.users;

import com.rslima.ricash.configuration.IdentityProviderProperties;
import com.rslima.ricash.ledgers.LedgerService;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateService;
import com.rslima.ricash.sql.SqlFiles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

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

    @Bean
    public IdentityProviderUsers identityProviderUsers(RestClient.Builder restClientBuilder,
                                                       IdentityProviderProperties identityProviderProperties) {
        return identityProviderProperties.managementConfigured()
                ? new Auth0IdentityProviderUsers(restClientBuilder, identityProviderProperties)
                : new UnmanagedIdentityProviderUsers();
    }

    @Bean
    public UserService userService(LedgerService ledgerService, UserRepository userRepository,
                                   IdentityProviderUsers identityProviderUsers,
                                   ExchangeRateService exchangeRateService) {
        return new UserServiceBean(ledgerService, userRepository, identityProviderUsers, exchangeRateService);
    }
}
