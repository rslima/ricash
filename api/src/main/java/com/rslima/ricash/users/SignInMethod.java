package com.rslima.ricash.users;

/**
 * One way a user signs in: an identity at the identity provider.
 *
 * @param provider   the identity provider's name for it, e.g. {@code google-oauth2}, or {@code auth0} for email and password
 * @param connection the connection it belongs to, e.g. {@code Username-Password-Authentication}
 * @param social     whether it is a social sign-in (Google and the like)
 */
public record SignInMethod(String provider, String connection, boolean social) {
}
