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
import com.stocknews.job.ScheduledJob;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The AI prompts and the job starts need an admin token; the status checks and the analysis calls do not. */
@WebMvcTest({PromptController.class, DigestController.class})
@Import(AdminAuthConfig.class)
class AdminOnlyCallsTest {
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
    private PromptService prompts;
    @MockitoBean
    private DigestService digest;
    @MockitoBean
    private JobSwitchService jobs;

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
    void theJobSwitchesAreForAnAdminOnly() throws Exception {
        mvc.perform(get("/api/jobs")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/jobs/DIGEST")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/jobs/DIGEST").header("Authorization", token("USER"))).andExpect(status().isForbidden());
    }

    @Test
    void promptsAreForAnAdminOnly() throws Exception {
        mvc.perform(get("/api/prompts")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/prompts/ipo-analysis")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/prompts/ipo-analysis")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/prompts").header("Authorization", token("USER"))).andExpect(status().isForbidden());
        verifyNoInteractions(prompts);
        when(prompts.findAll()).thenReturn(List.of());
        mvc.perform(get("/api/prompts").header("Authorization", token("ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void runningTheDigestIsForAnAdminOnlyButItsHealthCheckIsOpen() throws Exception {
        mvc.perform(post("/api/digest/run")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/digest/run").header("Authorization", token("USER"))).andExpect(status().isForbidden());
        verifyNoInteractions(digest);
        when(jobs.runByHand(eq(ScheduledJob.DIGEST), any())).thenAnswer(call -> call.<Supplier<?>>getArgument(1).get());
        mvc.perform(post("/api/digest/run").header("Authorization", token("ADMIN"))).andExpect(status().isOk());
        verify(digest).sendDailyDigest();
        mvc.perform(get("/api/digest/health")).andExpect(status().isOk());
    }

    @Test
    void theSyncStartsAreAdminCallsAndTheirStatusReadsAreNot() {
        AdminOnlyFilter filter = new AdminOnlyFilter(null, null);
        for (String path : new String[] {"/api/india/nse/sync", "/api/us/nasdaq/sync", "/api/mutual-funds/sync"}) {
            assertThat(filter.shouldNotFilter(request("POST", path))).as("POST " + path).isFalse();
            assertThat(filter.shouldNotFilter(request("GET", path))).as("GET " + path).isTrue();
        }
        assertThat(filter.shouldNotFilter(request("POST", "/api/market/us"))).isTrue();
        assertThat(filter.shouldNotFilter(request("POST", "/api/stocks/us/analysis"))).isTrue();
    }

    private static MockHttpServletRequest request(String method, String path) {
        return new MockHttpServletRequest(method, path);
    }
}
