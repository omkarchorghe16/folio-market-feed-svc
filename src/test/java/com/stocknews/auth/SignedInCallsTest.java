package com.stocknews.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.stocknews.digest.DigestController;
import com.stocknews.digest.DigestService;
import com.stocknews.job.JobSwitchService;
import com.stocknews.prompt.PromptController;
import com.stocknews.prompt.PromptService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** With the check on, every /api call needs a valid token of any role; only the deploy health check and the preflight are open. */
@WebMvcTest({PromptController.class, DigestController.class})
@Import(AdminAuthConfig.class)
@TestPropertySource(properties = "auth.require-sign-in=true")
class SignedInCallsTest {
    private static final RSAKey SIGNER = signer();

    @TestConfiguration
    static class Keys {
        @Bean
        @Primary
        JwksSource testKeys() {
            return () -> new JWKSet(SIGNER.toPublicJWK());
        }
    }

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private JobSwitchService jobs;
    @MockitoBean
    private PromptService prompts;
    @MockitoBean
    private DigestService digest;

    private static RSAKey signer() {
        try {
            return new RSAKeyGenerator(2048).keyID("test-key").generate();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String token(String role) {
        try {
            JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer("folio-accounts-api").subject("7").claim("role", role)
                    .jwtID(UUID.randomUUID().toString()).expirationTime(Date.from(Instant.now().plusSeconds(600))).build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims);
            jwt.sign(new RSASSASigner(SIGNER));
            return "Bearer " + jwt.serialize();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    void everyApiCallNeedsAValidTokenOfAnyRole() throws Exception {
        mvc.perform(get("/api/digest/status")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/digest/status").header("Authorization", "Bearer not-a-token")).andExpect(status().isUnauthorized());
        // A signed-in person passes the sign-in check (the path has no handler here, so 404 shows it got through).
        mvc.perform(get("/api/digest/status").header("Authorization", token("USER"))).andExpect(status().isNotFound());
    }

    @Test
    void theDeployHealthCheckAndThePreflightStayOpen() throws Exception {
        mvc.perform(get("/api/digest/health")).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/api/digest/status")
                .header("Origin", "http://localhost:4200").header("Access-Control-Request-Method", "GET"))
                .andExpect(status().is(org.hamcrest.Matchers.not(401)));
    }

    @Test
    void anAdminCallStillNeedsAnAdmin() throws Exception {
        mvc.perform(get("/api/prompts").header("Authorization", token("USER"))).andExpect(status().isForbidden());
    }
}
