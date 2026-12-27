package com.stocknews.ai;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.stocknews.auth.AdminAuthConfig;
import com.stocknews.auth.JwksSource;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Claude is paid and for administrators only: the backend refuses anyone else even on a direct call, AUTO never becomes
 * Claude, and only an administrator changes the switches and the model.
 */
@WebMvcTest({AiProvidersController.class, AiUsageController.class, RawAnswersController.class})
@Import({AdminAuthConfig.class, AiProviderAccessConfig.class, ClaudeProperties.class, GeminiProperties.class, GroqProperties.class, AiProviderAccessTest.Echo.class})
@TestPropertySource(properties = "auth.require-sign-in=false")
class AiProviderAccessTest {
    private static final RSAKey SIGNER = signer();

    @TestConfiguration
    static class Keys {
        @Bean
        @Primary
        JwksSource testKeys() {
            return () -> new JWKSet(SIGNER.toPublicJWK());
        }
    }

    /** Stands in for an analysis endpoint: answers with the choice the service would receive. */
    @RestController
    static class Echo {
        @PostMapping("/api/stocks/{symbol}/analysis")
        String analyse(@RequestParam(defaultValue = "AUTO") AiProviderChoice provider) {
            return provider.name();
        }
    }

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private AiProviderSettings settings;
    @MockitoBean
    private RawAnswers rawAnswers;
    @MockitoBean
    private AiUsageService usageService;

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

    @BeforeEach
    void claudeIsOnWithAKey() {
        when(settings.isClaudeEnabled()).thenReturn(true);
        when(settings.isClaudeConfigured()).thenReturn(true);
        when(settings.claudeModel()).thenReturn("claude-sonnet-5-5");
    }

    private String ask(String role, String query) throws Exception {
        var request = post("/api/stocks/AAPL/analysis" + query);
        if (role != null) {
            request.header("Authorization", token(role));
        }
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void anAdminKeepsTheChoiceTheyAskedForAndAutoNeverBecomesClaude() throws Exception {
        org.junit.jupiter.api.Assertions.assertEquals("AUTO", ask("ADMIN", ""));
        org.junit.jupiter.api.Assertions.assertEquals("AUTO", ask("ADMIN", "?provider=AUTO"));
        org.junit.jupiter.api.Assertions.assertEquals("CLAUDE", ask("ADMIN", "?provider=CLAUDE"));
        org.junit.jupiter.api.Assertions.assertEquals("GEMINI", ask("ADMIN", "?provider=GEMINI"));
        org.junit.jupiter.api.Assertions.assertEquals("GROQ", ask("ADMIN", "?provider=GROQ"));
    }

    @Test
    void everyoneElseKeepsGeminiThenGroqAndCannotAskForClaude() throws Exception {
        for (String role : new String[] {"USER", null}) {
            org.junit.jupiter.api.Assertions.assertEquals("AUTO", ask(role, ""));
            org.junit.jupiter.api.Assertions.assertEquals("AUTO", ask(role, "?provider=AUTO"));
            for (String claude : new String[] {"CLAUDE"}) {
                var request = post("/api/stocks/AAPL/analysis?provider=" + claude);
                if (role != null) {
                    request.header("Authorization", token(role));
                }
                mvc.perform(request).andExpect(status().isForbidden())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                        .andExpect(jsonPath("$.detail").value("Only an admin can use Claude."));
            }
        }
    }

    @Test
    void whileClaudeIsOffEvenAnAdminKeepsAutoAndIsRefusedClaude() throws Exception {
        when(settings.isClaudeEnabled()).thenReturn(false);

        org.junit.jupiter.api.Assertions.assertEquals("AUTO", ask("ADMIN", ""));
        mvc.perform(post("/api/stocks/AAPL/analysis?provider=CLAUDE").header("Authorization", token("ADMIN")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("switched off")));
    }

    @Test
    void theProviderListSaysClaudeIsAvailableToAnAdminOnly() throws Exception {
        mvc.perform(get("/api/ai/providers").header("Authorization", token("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.claude.available").value(true)).andExpect(jsonPath("$.claude.paid").value(true))
                .andExpect(jsonPath("$.claude.model").value("claude-sonnet-5-5"));
        for (String role : new String[] {"USER", null}) {
            var request = get("/api/ai/providers");
            if (role != null) {
                request.header("Authorization", token(role));
            }
            mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.claude.available").value(false))
                    .andExpect(jsonPath("$.claude.model").doesNotExist());
        }
    }

    @Test
    void onlyAnAdminReadsTheUsage() throws Exception {
        mvc.perform(get("/api/ai/providers/usage")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ai/providers/usage").header("Authorization", token("USER"))).andExpect(status().isForbidden());
        verifyNoInteractions(usageService);

        mvc.perform(get("/api/ai/providers/usage").header("Authorization", token("ADMIN"))).andExpect(status().isOk());
        verify(usageService).today();
    }

    @Test
    void onlyAnAdminReadsOrChangesTheSwitchAndTheModel() throws Exception {
        String body = "{\"enabled\":true,\"model\":\"claude-haiku-5-5\"}";
        mvc.perform(get("/api/ai/providers/claude")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/ai/providers/claude").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/ai/providers/claude").header("Authorization", token("USER")).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isForbidden());
        verifyNoInteractions(settingsUpdates());

        mvc.perform(put("/api/ai/providers/claude").header("Authorization", token("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.models[0].id").value("claude-sonnet-5-5")).andExpect(jsonPath("$.apiKey").doesNotExist());
        verify(settings).updateClaude(true, "claude-haiku-5-5");
    }

    @Test
    void theListOffersOnlyTheProvidersThatAreOn() throws Exception {
        when(settings.isEnabled(AiProvider.GEMINI)).thenReturn(true);
        when(settings.isClaudeEnabled()).thenReturn(false);

        mvc.perform(get("/api/ai/providers").header("Authorization", token("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.providers").value(org.hamcrest.Matchers.contains("GEMINI")));
    }

    @Test
    void onlyAnAdminReadsOrChangesAProvidersSwitch() throws Exception {
        mvc.perform(get("/api/ai/providers/switches")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/ai/providers/switches/GROQ").header("Authorization", token("USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isForbidden());

        mvc.perform(put("/api/ai/providers/switches/GROQ").header("Authorization", token("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk())
                .andExpect(jsonPath("$[2].provider").value("CLAUDE")).andExpect(jsonPath("$[2].paid").value(true));
        verify(settings).setEnabled(AiProvider.GROQ, false);
    }

    @Test
    void onlyAnAdminReadsARawAnswer() throws Exception {
        String url = "/api/ai/raw?kind=stock&provider=GEMINI&generatedAt=2026-12-25T10:00:00.123456Z";
        when(rawAnswers.find(org.mockito.ArgumentMatchers.eq("stock"), org.mockito.ArgumentMatchers.eq(AiProvider.GEMINI),
                org.mockito.ArgumentMatchers.any())).thenReturn(java.util.Optional.of(
                        java.util.List.of(new RawAnswers.Part("ANSWER", "m", "{\"summary\":\"S\"}"))));

        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", token("USER"))).andExpect(status().isForbidden());
        mvc.perform(get(url).header("Authorization", token("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.parts[0].text").value("{\"summary\":\"S\"}"));
    }

    /** The mock again, as a target for "never called" checks on the refused calls (updateClaude is the only write). */
    private AiProviderSettings settingsUpdates() {
        org.mockito.Mockito.clearInvocations(settings);
        return settings;
    }
}
