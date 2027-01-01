package com.stocknews.holdingsfile;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.stocknews.ai.AiProvider;
import com.stocknews.ai.AiProviderAccessConfig;
import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderSettings;
import com.stocknews.auth.AdminAuthConfig;
import com.stocknews.auth.JwksSource;
import com.stocknews.marketdata.symbols.SymbolMarket;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** Every signed-in person sends a file; Claude stays with administrators, and so do the switches of the file types. */
@WebMvcTest(HoldingsFileController.class)
@Import({AdminAuthConfig.class, AiProviderAccessConfig.class})
@TestPropertySource(properties = "auth.require-sign-in=false")
class HoldingsFileControllerTest {
    private static final RSAKey SIGNER = signer();

    @TestConfiguration
    static class Keys {
        @Bean
        @Primary
        JwksSource testKeys() {
            return () -> new JWKSet(SIGNER.toPublicJWK());
        }
    }

    private static final String FILES = "/api/ai/holdings-files/";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private AiProviderSettings settings;
    @MockitoBean
    private HoldingsFileService service;
    @MockitoBean
    private HoldingsFileSwitches switches;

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

    private MockMultipartHttpServletRequestBuilder send(String path) {
        return multipart(FILES + path).file(new MockMultipartFile("file", "x.csv", "text/csv", new byte[] {'a'}));
    }

    @Test
    void readsAFileAndPassesTheNamesToHide() throws Exception {
        when(service.analyze(any(), any(), any(), any())).thenReturn(new HoldingsFileResult(HoldingsFileType.CSV, AiProvider.GEMINI,
                "model", false, false, List.of(new HoldingsFileResult.Holding("CHIP", "Chip Maker", "STOCK", BigDecimal.TEN, null, true)), ""));

        mvc.perform(send("us").param("ownName", "Test Person").header("Authorization", token("USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.holdings[0].symbol").value("CHIP"))
                .andExpect(jsonPath("$.holdings[0].quantity").value(10));
        verify(service).analyze(SymbolMarket.US, new byte[] {'a'}, List.of("Test Person"), AiProviderChoice.AUTO);

        mvc.perform(send("france")).andExpect(status().isNotFound());
    }

    @Test
    void claudeIsForAdministrators() throws Exception {
        when(settings.isClaudeEnabled()).thenReturn(true);
        mvc.perform(send("us?provider=CLAUDE").header("Authorization", token("USER"))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
        mvc.perform(send("us?provider=CLAUDE").header("Authorization", token("ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void everyoneReadsTheTypesAndOnlyAnAdministratorSwitchesThem() throws Exception {
        when(switches.list()).thenReturn(List.of(new HoldingsFileSwitches.TypeSwitch(HoldingsFileType.PDF, "PDF", true)));
        mvc.perform(get(FILES + "types").header("Authorization", token("USER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("PDF")).andExpect(jsonPath("$[0].enabled").value(true));

        var change = put(FILES + "types/PDF").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}");
        mvc.perform(change).andExpect(status().isUnauthorized());
        mvc.perform(change.header("Authorization", token("USER"))).andExpect(status().isForbidden());
        verify(switches, never()).setEnabled(any(), anyBoolean());

        mvc.perform(put(FILES + "types/PDF").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")
                .header("Authorization", token("ADMIN"))).andExpect(status().isOk());
        verify(switches).setEnabled(HoldingsFileType.PDF, false);
    }

    /** Spring decodes an address before it finds the controller, so the checks must read the decoded address too. */
    @Test
    void anEncodedAddressDoesNotGetPastTheChecks() throws Exception {
        mvc.perform(put(URI.create(FILES + "%74ypes/PDF")).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")
                .header("Authorization", token("USER"))).andExpect(status().isForbidden());
        mvc.perform(multipart(URI.create("/api/ai/holdings%2Dfiles/us?provider=CLAUDE"))
                .file(new MockMultipartFile("file", new byte[] {'a'})).header("Authorization", token("USER")))
                .andExpect(status().isForbidden());
    }
}
