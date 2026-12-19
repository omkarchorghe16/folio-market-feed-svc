package com.stocknews.auth;

import com.nimbusds.jose.jwk.JWKSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.ParseException;
import java.time.Duration;

/** Loads the keys from folio-accounts-api over HTTP. */
public class HttpJwksSource implements JwksSource {
    private static final Logger log = LoggerFactory.getLogger(HttpJwksSource.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final URI uri;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public HttpJwksSource(String jwksUrl) {
        this.uri = URI.create(jwksUrl);
    }

    @Override
    public JWKSet load() {
        try {
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new InvalidTokenException("The token keys are not available");
            }
            return JWKSet.parse(response.body());
        } catch (IOException | ParseException exception) {
            log.warn("Could not load the token keys from {}: {}", uri.getHost(), exception.getClass().getSimpleName());
            throw new InvalidTokenException("The token keys are not available");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new InvalidTokenException("The token keys are not available");
        }
    }
}
