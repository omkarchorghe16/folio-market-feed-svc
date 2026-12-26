package com.stocknews.common.exception;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/**
 * Builds the one error body every call of this service answers with: an RFC 9457 problem
 * ({@code application/problem+json}: {@code type}, {@code title}, {@code status}, {@code detail}, {@code instance}) plus
 * members the Angular app already reads or that match the other two APIs: {@code message} (the same text as
 * {@code detail}), {@code details} and {@code errors} (field name to message, the same map; empty when no field is
 * meant) and {@code timestamp}.
 */
public final class Problems {
    private Problems() {
    }

    public static ProblemDetail of(HttpStatusCode status, String message) {
        return of(status, message, Map.of());
    }

    public static ProblemDetail of(HttpStatusCode status, String message, Map<String, String> fields) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
        // Spring 7 leaves the default type out of the JSON; clients were promised the member.
        problem.setType(URI.create("about:blank"));
        problem.setTitle(status instanceof HttpStatus known ? known.getReasonPhrase() : null);
        problem.setProperty("message", message);
        problem.setProperty("details", fields);
        problem.setProperty("errors", fields);
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}
