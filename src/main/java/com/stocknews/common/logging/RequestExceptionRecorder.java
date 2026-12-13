package com.stocknews.common.logging;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

/**
 * Remembers the exception of a failed request for {@link RequestLoggingFilter}. It resolves nothing, so the
 * exception handlers and Spring's defaults build the response as before.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestExceptionRecorder implements HandlerExceptionResolver {

    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response,
                                         Object handler, Exception exception) {
        request.setAttribute(RequestLoggingFilter.EXCEPTION_ATTRIBUTE, exception);
        return null;
    }
}
