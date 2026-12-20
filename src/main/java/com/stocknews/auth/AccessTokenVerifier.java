package com.stocknews.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Checks an access token (RS256 JWT) made by folio-accounts-api against its public key, the issuer and the expiry. The
 * keys are kept in memory; an unknown key id causes one reload, at most every few seconds. Whether the sign in was ended
 * early (logout, password change) is not known here: a token works until it expires, 15 minutes at most.
 */
public class AccessTokenVerifier {
    private static final String ROLE_CLAIM = "role";
    private static final String ADMIN_ROLE = "ADMIN";

    private final JwksSource keySource;
    private final AuthSettings properties;
    private final Clock clock;
    private JWKSet keys;
    private Instant loadedAt = Instant.MIN;

    public AccessTokenVerifier(JwksSource keySource, AuthSettings properties, Clock clock) {
        this.keySource = keySource;
        this.properties = properties;
        this.clock = clock;
    }

    /** @throws InvalidTokenException when the token is not valid now, or the keys cannot be loaded */
    public AuthenticatedUser verify(String token) {
        try {
            SignedJWT parsed = SignedJWT.parse(token);
            if (!JWSAlgorithm.RS256.equals(parsed.getHeader().getAlgorithm())) {
                throw new InvalidTokenException("Invalid token");
            }
            RSAKey key = findKey(parsed.getHeader().getKeyID());
            if (!parsed.verify(new RSASSAVerifier(key))) {
                throw new InvalidTokenException("Invalid token");
            }
            JWTClaimsSet claims = parsed.getJWTClaimsSet();
            Date expires = claims.getExpirationTime();
            String subject = claims.getSubject();
            if (!properties.issuer().equals(claims.getIssuer()) || expires == null || subject == null
                    || !expires.toInstant().isAfter(clock.instant())) {
                throw new InvalidTokenException("Invalid token");
            }
            return new AuthenticatedUser(Long.parseLong(subject),
                    ADMIN_ROLE.equals(claims.getStringClaim(ROLE_CLAIM)));
        } catch (ParseException | JOSEException | NumberFormatException exception) {
            throw new InvalidTokenException("Invalid token");
        }
    }

    private synchronized RSAKey findKey(String keyId) {
        JWK known = lookup(keyId);
        if (known == null && canReload()) {
            keys = keySource.load();
            loadedAt = clock.instant();
            known = lookup(keyId);
        }
        if (!(known instanceof RSAKey rsaKey)) {
            throw new InvalidTokenException("Invalid token");
        }
        return rsaKey;
    }

    private JWK lookup(String keyId) {
        return keys == null || keyId == null ? null : keys.getKeyByKeyId(keyId);
    }

    private boolean canReload() {
        return Duration.between(loadedAt, clock.instant()).getSeconds() >= properties.refreshSeconds();
    }
}
