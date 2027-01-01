package com.stocknews;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Keeps docs/openapi.json, the committed copy of the generated OpenAPI document, equal to what the code produces.
 * After changing an endpoint run: mvn test -Dtest=OpenApiSnapshotTest -Dopenapi.update=true
 * then python3 scripts/openapi-to-md.py to refresh docs/api-reference.md, and commit both.
 */
@SpringBootTest(properties = {"research.cooldown-seconds=0"})
@AutoConfigureMockMvc
class OpenApiSnapshotTest {
    private static final Path SNAPSHOT = Path.of("docs", "openapi.json");

    @Autowired MockMvc mvc;

    @Test
    void committedOpenApiDocumentMatchesTheCode() throws Exception {
        String body = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().enable(SerializationFeature.INDENT_OUTPUT)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
        JsonNode document = mapper.readTree(body);
        // The server URL depends on how the document was requested, not on the code.
        ((ObjectNode) document).remove("servers");
        Object sorted = mapper.treeToValue(document, Object.class);
        String current = mapper.writeValueAsString(sorted) + "\n";

        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, current, StandardCharsets.UTF_8);
            return;
        }
        assertThat(SNAPSHOT).as("run: mvn test -Dtest=OpenApiSnapshotTest -Dopenapi.update=true").exists();
        assertThat(Files.readString(SNAPSHOT, StandardCharsets.UTF_8))
                .as("docs/openapi.json is out of date; run: mvn test -Dtest=OpenApiSnapshotTest -Dopenapi.update=true")
                .isEqualTo(current);
    }

    /** Swagger must explain every endpoint, parameter and request field: in an annotation or in openapi/descriptions.properties. */
    @Test
    void everythingACallerNeedsIsDescribed() throws Exception {
        JsonNode document = JsonMapper.builder().build().readTree(mvc.perform(get("/v3/api-docs")).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        List<String> missing = new ArrayList<>();
        document.get("paths").properties().forEach(path -> path.getValue().properties().forEach(call -> {
            String name = call.getKey() + " " + path.getKey();
            for (String text : List.of("summary", "description")) {
                if (call.getValue().path(text).asString("").isBlank()) {
                    missing.add(name + ": " + text);
                }
            }
            for (JsonNode parameter : call.getValue().path("parameters")) {
                if (parameter.path("description").asString("").isBlank()) {
                    missing.add(name + ": parameter " + parameter.path("name").asString(""));
                }
            }
        }));
        document.get("components").get("schemas").properties().stream().filter(schema -> schema.getKey().endsWith("Request"))
                .forEach(schema -> schema.getValue().path("properties").properties().forEach(field -> {
                    if (field.getValue().path("description").asString("").isBlank()) {
                        missing.add(schema.getKey() + "." + field.getKey());
                    }
                }));
        assertThat(missing).isEmpty();
    }

    /** The Authorize button of Swagger sends the access token with every call that needs one. */
    @Test
    void swaggerSendsTheAccessTokenExceptToOpenCalls() throws Exception {
        JsonNode document = JsonMapper.builder().build().readTree(mvc.perform(get("/v3/api-docs")).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(document.at("/components/securitySchemes/accessToken/scheme").asString("")).isEqualTo("bearer");
        assertThat(document.at("/security/0").has("accessToken")).isTrue();
        document.get("paths").properties().forEach(path -> path.getValue().properties().forEach(call -> {
            JsonNode own = call.getValue().path("security");
            boolean open = own.isArray() && own.isEmpty();
            assertThat(open).as(call.getKey() + " " + path.getKey()).isEqualTo(path.getKey().equals("/api/digest/health"));
        }));
    }
}
