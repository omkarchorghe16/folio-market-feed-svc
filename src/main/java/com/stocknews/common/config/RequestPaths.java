package com.stocknews.common.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * The path of a request as Spring matches it to a controller: decoded and without matrix parameters. A filter that decides
 * who may call something must read this and not getRequestURI(), where /api/%75sers or /api/users;x is another text for the
 * same controller.
 */
public final class RequestPaths {
    private RequestPaths() {
    }

    public static String of(HttpServletRequest request) {
        StringBuilder path = new StringBuilder();
        for (PathContainer.Element element : ServletRequestPathUtils.parse(request).pathWithinApplication().elements()) {
            path.append(element instanceof PathContainer.PathSegment segment ? segment.valueToMatch() : element.value());
        }
        return path.toString();
    }
}
