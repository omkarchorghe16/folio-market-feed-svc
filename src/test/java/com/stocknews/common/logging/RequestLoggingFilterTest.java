package com.stocknews.common.logging;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingFilterTest {
    private final RequestLoggingFilter filter = new RequestLoggingFilter();

    @Test
    void keepsASafeRequestIdAndLeavesTheQueryOutOfTheLog(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/stocks");
        request.setQueryString("apikey=secret");
        request.addHeader("X-Request-ID", "abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals("abc-123", response.getHeader("X-Request-ID"));
        assertTrue(output.getOut().contains("Request completed: GET /api/stocks status=200"));
        assertFalse(output.getOut().contains("secret"));
        assertNull(MDC.get("requestId"));
    }

    @Test
    void replacesAnUnsafeRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/stocks");
        request.addHeader("X-Request-ID", "bad id\nforged");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String requestId = response.getHeader("X-Request-ID");
        assertNotNull(requestId);
        assertTrue(requestId.matches("[a-f0-9]{12}"));
    }

    @Test
    void logsAnUnhandledExceptionWithItsRedactedStackTraceAndAnswers500(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/digest/run");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            throw new ServletException("Call failed: https://api.example.test/data?token=secret");
        });

        assertEquals(500, response.getStatus());
        assertTrue(output.getOut().contains("Request failed: POST /api/digest/run status=500"));
        assertTrue(output.getOut().contains("jakarta.servlet.ServletException"));
        assertFalse(output.getOut().contains("token=secret"));
    }

    @Test
    void reportsTheRecordedExceptionOfARejectedRequest(CapturedOutput output) throws IOException, ServletException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/sectors");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            new RequestExceptionRecorder().resolveException(request, response, null,
                    new IllegalArgumentException("not logged"));
            response.setStatus(400);
        });

        assertTrue(output.getOut().contains("status=400"));
        assertTrue(output.getOut().contains("error=IllegalArgumentException"));
        assertFalse(output.getOut().contains("not logged"));
    }
}
