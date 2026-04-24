package com.grid07.api.exception;

import com.grid07.api.dto.response.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Centralised exception → HTTP response mapping.
 * All unhandled exceptions are caught here and converted to the ApiError envelope
 * so clients always receive consistent, machine-readable error payloads.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /* ------------------------------------------------------------------ */
    /* 404 – Resource not found                                             */
    /* ------------------------------------------------------------------ */

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(
            ResourceNotFoundException ex, HttpServletRequest req) {

        log.warn("Resource not found: {}", ex.getMessage());
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), req, null);
    }

    /* ------------------------------------------------------------------ */
    /* 409 – Conflict (duplicate like, etc.)                                */
    /* ------------------------------------------------------------------ */

    @ExceptionHandler(DuplicateLikeException.class)
    public ResponseEntity<ApiError> handleDuplicate(
            DuplicateLikeException ex, HttpServletRequest req) {

        log.warn("Duplicate action: {}", ex.getMessage());
        return build(HttpStatus.CONFLICT, ex.getMessage(), req, null);
    }

    /* ------------------------------------------------------------------ */
    /* 429 – Guardrail violation                                            */
    /* ------------------------------------------------------------------ */

    @ExceptionHandler(GuardrailException.class)
    public ResponseEntity<ApiError> handleGuardrail(
            GuardrailException ex, HttpServletRequest req) {

        log.warn("Guardrail [{}] rejected request: {}", ex.getGuardrailType(), ex.getMessage());
        return build(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), req, null);
    }

    /* ------------------------------------------------------------------ */
    /* 400 – Bean validation failures                                       */
    /* ------------------------------------------------------------------ */

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest req) {

        List<ApiError.FieldError> fieldErrors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(fe -> new ApiError.FieldError(fe.getField(), fe.getDefaultMessage()))
                .toList();

        log.warn("Validation failed: {}", fieldErrors);
        return build(HttpStatus.BAD_REQUEST, "Validation failed", req, fieldErrors);
    }

    /* ------------------------------------------------------------------ */
    /* 400 – Illegal argument (e.g., unknown authorType string)             */
    /* ------------------------------------------------------------------ */

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegal(
            IllegalArgumentException ex, HttpServletRequest req) {

        log.warn("Illegal argument: {}", ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), req, null);
    }

    /* ------------------------------------------------------------------ */
    /* 500 – Catch-all                                                      */
    /* ------------------------------------------------------------------ */

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(
            Exception ex, HttpServletRequest req) {

        log.error("Unexpected error", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", req, null);
    }

    /* ------------------------------------------------------------------ */
    /* Helpers                                                              */
    /* ------------------------------------------------------------------ */

    private ResponseEntity<ApiError> build(
            HttpStatus status,
            String message,
            HttpServletRequest req,
            List<ApiError.FieldError> fieldErrors) {

        ApiError body = new ApiError(
                LocalDateTime.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                req.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.status(status).body(body);
    }
}
