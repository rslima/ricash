package com.rslima.ricash.users;

import lombok.extern.slf4j.Slf4j;

/** No management client configured (development, tests): identities are kept. */
@Slf4j
public class UnmanagedIdentityProviderUsers implements IdentityProviderUsers {

    @Override
    public void delete(String subject) {
        log.info("No identity provider management client configured; kept the sign-in identity");
    }
}
