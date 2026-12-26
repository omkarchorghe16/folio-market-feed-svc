package com.stocknews.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ControlCharacterFilterTest {
    // Built as Spring Boot builds its own: with the date module and the ProblemDetail mixin the filter relies on.
    private final ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class).build();
    private final ControlCharacterFilter filter = new ControlCharacterFilter(mapper);

    private MockHttpServletResponse call(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void aValueWithALineBreakIsRefusedWithAProblemAndOrdinaryValuesPass() throws Exception {
        MockHttpServletRequest forged = new MockHttpServletRequest("GET", "/api/india/nse/symbols");
        forged.setParameter("query", "RELIANCE\nERROR [fake] admin signed in");
        MockHttpServletResponse refused = call(forged);

        assertThat(refused.getStatus()).isEqualTo(400);
        assertThat(refused.getContentType()).startsWith("application/problem+json");
        JsonNode body = mapper.readTree(refused.getContentAsString());
        assertThat(body.get("status").asInt(0)).isEqualTo(400);
        assertThat(body.get("message").asString("")).isEqualTo("The request contains a line break.");
        assertThat(refused.getContentAsString()).doesNotContain("fake");

        MockHttpServletRequest ordinary = new MockHttpServletRequest("GET", "/api/india/nse/symbols");
        ordinary.setParameter("query", "reli & co.");
        assertThat(call(ordinary).getStatus()).isEqualTo(200);
    }

    @Test
    void aLineBreakInAParameterNameOrTheEncodedPathIsRefusedToo() throws Exception {
        MockHttpServletRequest name = new MockHttpServletRequest("GET", "/api/x");
        name.setParameter("a\rb", "1");
        assertThat(call(name).getStatus()).isEqualTo(400);

        assertThat(call(new MockHttpServletRequest("GET", "/api/india/tapetide/quote/AB%0aC")).getStatus()).isEqualTo(400);
        assertThat(call(new MockHttpServletRequest("GET", "/api/india/tapetide/quote/AB%0DC")).getStatus()).isEqualTo(400);
        assertThat(call(new MockHttpServletRequest("GET", "/api/india/tapetide/quote/AB%20C")).getStatus()).isEqualTo(200);
    }

    @Test
    void probesAreNeverChecked() throws Exception {
        MockHttpServletRequest probe = new MockHttpServletRequest("GET", "/actuator/health");
        probe.setParameter("x", "a\nb");

        assertThat(call(probe).getStatus()).isEqualTo(200);
    }
}
