package com.stocknews.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.research.ResearchIndustryController;
import com.stocknews.research.ResearchIndustryResponse;
import com.stocknews.research.ResearchIndustryService;
import com.stocknews.research.ResearchSectorController;
import com.stocknews.research.ResearchSectorResponse;
import com.stocknews.research.ResearchSectorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Only an admin adds a sector or an industry; reading and every other call is untouched. */
@WebMvcTest({ResearchSectorController.class, ResearchIndustryController.class})
@Import(AdminAuthConfig.class)
class AdminOnlyFilterTest {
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
    private ResearchSectorService sectors;
    @MockitoBean
    private ResearchIndustryService industries;

    private static RSAKey signer() {
        try {
            return new RSAKeyGenerator(2048).keyID("test-key").generate();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Signed by the right key, right issuer, not expired, but without the sub claim that names the account. */
    private static String tokenWithoutSubject() {
        try {
            JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer("folio-accounts-api").claim("role", "ADMIN")
                    .expirationTime(Date.from(Instant.now().plusSeconds(600))).build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims);
            jwt.sign(new RSASSASigner(SIGNER));
            return "Bearer " + jwt.serialize();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String token(String role, String issuer, Instant expires) {
        try {
            JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).subject("7").claim("role", role)
                    .jwtID(UUID.randomUUID().toString()).expirationTime(Date.from(expires)).build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims);
            jwt.sign(new RSASSASigner(SIGNER));
            return "Bearer " + jwt.serialize();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String admin() {
        return token("ADMIN", "folio-accounts-api", Instant.now().plusSeconds(600));
    }

    private static final String SECTOR = "{\"market\":\"US\",\"name\":\"Space\"}";
    private static final String INDUSTRY = "{\"market\":\"US\",\"name\":\"Rockets\"}";

    @Test
    void addingASectorOrIndustryNeedsAnAdminToken() throws Exception {
        for (String path : new String[] {"/api/research/sectors", "/api/research/sectors/3/industries"}) {
            String body = path.endsWith("industries") ? INDUSTRY : SECTOR;
            // The filter refuses with the same RFC 9457 problem as the controllers.
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.title").value("Unauthorized"))
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.detail").value("Sign in as an admin to use this call"))
                    .andExpect(jsonPath("$.instance").value(path))
                    .andExpect(jsonPath("$.message").value("Sign in as an admin to use this call"))
                    .andExpect(jsonPath("$.details").isMap());
            mvc.perform(post(path).header("Authorization", "Bearer not-a-token").contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isUnauthorized());
            mvc.perform(post(path).header("Authorization", token("ADMIN", "someone-else", Instant.now().plusSeconds(600)))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
            mvc.perform(post(path).header("Authorization", token("ADMIN", "folio-accounts-api", Instant.now().minusSeconds(5)))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
            mvc.perform(post(path).header("Authorization", tokenWithoutSubject())
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
            mvc.perform(post(path).header("Authorization", token("USER", "folio-accounts-api", Instant.now().plusSeconds(600)))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(sectors, industries);
    }

    @Test
    void anAdminAddsASectorAndAnIndustry() throws Exception {
        when(sectors.createSector(any())).thenReturn(new ResearchSectorResponse(9, "Space", null, false, List.of(), null));
        when(industries.createIndustry(any(), any())).thenReturn(new ResearchIndustryResponse(5, "Rockets", null, false, List.of(), null));
        mvc.perform(post("/api/research/sectors").header("Authorization", admin())
                .contentType(MediaType.APPLICATION_JSON).content(SECTOR)).andExpect(status().isCreated());
        mvc.perform(post("/api/research/sectors/3/industries").header("Authorization", admin())
                .contentType(MediaType.APPLICATION_JSON).content(INDUSTRY)).andExpect(status().isCreated());
    }

    @Test
    void removingASectorNeedsAnAdminToken() throws Exception {
        String path = "/api/research/sectors/3";
        mvc.perform(delete(path).param("market", "US")).andExpect(status().isUnauthorized());
        mvc.perform(delete(path).param("market", "US").header("Authorization", "Bearer not-a-token")).andExpect(status().isUnauthorized());
        mvc.perform(delete(path).param("market", "US")
                .header("Authorization", token("USER", "folio-accounts-api", Instant.now().plusSeconds(600)))).andExpect(status().isForbidden());
        verifyNoInteractions(sectors, industries);
        mvc.perform(delete(path).param("market", "US").header("Authorization", admin())).andExpect(status().isNoContent());
        verify(sectors).deleteSector(SectorMarket.US, 3);
    }

    @Test
    void readingSectorsNeedsNoToken() throws Exception {
        when(sectors.listSectors(SectorMarket.US)).thenReturn(List.of());
        mvc.perform(get("/api/research/sectors").param("market", "US")).andExpect(status().isOk());
        mvc.perform(get("/api/research/sectors/3/industries").param("market", "US")).andExpect(status().isOk());
    }

    @org.junit.jupiter.api.Test
    void promptsPathsAreMatchedWithoutARegularExpression() {
        for (String path : new String[] {"/api/prompts", "/api/prompts/", "/api/prompts/sector", "/api/prompts/sector/"}) {
            org.junit.jupiter.api.Assertions.assertTrue(AdminOnlyFilter.isPromptsPath(path), path);
        }
        for (String path : new String[] {"/api/promptsx", "/api/prompts//", "/api/prompts/a/b", "/api/other", "/api/prompt"}) {
            org.junit.jupiter.api.Assertions.assertFalse(AdminOnlyFilter.isPromptsPath(path), path);
        }
    }
}
