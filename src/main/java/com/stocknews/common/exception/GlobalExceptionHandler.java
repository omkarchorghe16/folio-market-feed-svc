package com.stocknews.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/** Shapes every error as an RFC 9457 problem (see {@link Problems}). */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        return Problems.of(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ProblemDetail handleDuplicate(DuplicateResourceException ex) {
        return Problems.of(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(ResearchRejectedException.class)
    public ProblemDetail handleResearchRejected(ResearchRejectedException ex) {
        return Problems.of(ex.getStatus(), ex.getMessage());
    }

    @ExceptionHandler(SyncRejectedException.class)
    public ProblemDetail handleSyncRejected(SyncRejectedException ex) {
        return Problems.of(ex.getStatus(), ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleIntegrity(DataIntegrityViolationException ex) {
        return Problems.of(
                HttpStatus.CONFLICT, "Database constraint violated (duplicate or still referenced).");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> errors.put(fe.getField(), fe.getDefaultMessage()));
        return Problems.of(HttpStatus.BAD_REQUEST, "Validation failed", errors);
    }

    /** A request parameter or path value that breaks its constraint (for example a pattern) is the caller's error. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(violation ->
                errors.put(violation.getPropertyPath().toString(), violation.getMessage()));
        return Problems.of(HttpStatus.BAD_REQUEST, "Validation failed", errors);
    }

    /** A request parameter of the wrong type, or a body that is not the JSON the endpoint reads. */
    @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    public ProblemDetail handleMalformed(Exception ex) {
        return Problems.of(HttpStatus.BAD_REQUEST, "Invalid request parameter or JSON body");
    }

    /**
     * Spring's own request errors (an unsupported media type, a missing parameter, an unknown path, ...) and
     * ResponseStatusException keep the status and headers they carry; anything else is a server error whose cause is
     * only logged.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse framework) {
            if (framework.getStatusCode().is5xxServerError()) {
                log.warn("Request failed with {}: method={} path={}", framework.getStatusCode().value(),
                        request.getMethod(), request.getRequestURI().replaceAll("[\\r\\n\\p{Cntrl}]", "?"));
            }
            return ResponseEntity.status(framework.getStatusCode()).headers(framework.getHeaders())
                    .body(Problems.of(framework.getStatusCode(), framework.getBody().getDetail()));
        }
        log.error("Unhandled API exception: method={} path={}", request.getMethod(),
                request.getRequestURI().replaceAll("[\\r\\n\\p{Cntrl}]", "?"), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error"));
    }
}
