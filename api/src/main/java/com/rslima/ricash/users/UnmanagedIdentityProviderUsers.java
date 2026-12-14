package com.rslima.ricash.users;

import lombok.extern.slf4j.Slf4j;

import java.util.List;

/**
 * No management client configured (development, tests): identities are kept,
 * and linked sign-ins stay separate users (their data still moves).
 */
@Slf4j
public class UnmanagedIdentityProviderUsers implements IdentityProviderUsers {

    @Override
    public void delete(String subject) {
        log.info("No identity provider management client configured; kept the sign-in identity");
    }

    @Override
    public void link(String subject, String otherSubject) {
        log.info("No identity provider management client configured; the sign-ins stay separate");
    }

    @Override
    public List<SignInMethod> signInMethods(String subject) {
        return List.of();
    }
}
