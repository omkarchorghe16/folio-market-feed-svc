package com.stocknews.auth;

/**
 * How access tokens made by folio-accounts-api are checked.
 *
 * @param jwksUrl        where the public keys of the token signer are served (its /api/v1/auth/jwks)
 * @param issuer         the issuer a token must carry
 * @param refreshSeconds the least time between two reloads of the keys when a token names a key that is not known
 */
public record AuthSettings(String jwksUrl, String issuer, int refreshSeconds) {
}
