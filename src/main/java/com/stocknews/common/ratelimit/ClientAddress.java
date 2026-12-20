package com.stocknews.common.ratelimit;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The address of the caller as the proxy in front of this service saw it. nginx appends the address it sees to
 * {@code X-Forwarded-For}, so only the LAST entry can be trusted: a caller can write anything before it. Without the
 * header (a direct call) it is the connection's address.
 */
final class ClientAddress {
    private ClientAddress() {
    }

    static String of(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String last = forwarded.substring(forwarded.lastIndexOf(',') + 1).trim();
            if (!last.isEmpty()) {
                return last;
            }
        }
        return request.getRemoteAddr();
    }
}
