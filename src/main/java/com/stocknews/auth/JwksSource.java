package com.stocknews.auth;

import com.nimbusds.jose.jwk.JWKSet;

/** Where the public keys of the token signer come from. */
public interface JwksSource {

    /** @throws InvalidTokenException when the keys cannot be loaded now */
    JWKSet load();
}
