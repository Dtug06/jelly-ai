package com.jellyai;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiErrors {
    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);
    record Body(String code, String message, UUID requestId, boolean retryable) {}

    static ResponseEntity<Body> response(int status, String code, String message, boolean retryable) {
        return ResponseEntity.status(status).header("Cache-Control", "no-store")
                .body(new Body(code, message, UUID.randomUUID(), retryable));
    }

    // Used by the security filter before MVC. Inputs are fixed literals, never request data.
    static void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().printf(
                "{\"code\":\"%s\",\"message\":\"%s\",\"requestId\":\"%s\",\"retryable\":false}",
                code, message, UUID.randomUUID());
    }

    @ExceptionHandler(com.jellyai.conversation.ConversationFault.class)
    ResponseEntity<Body> conversationFailure(com.jellyai.conversation.ConversationFault failure) {
        String message = switch (failure.code()) {
            case "NOT_FOUND" -> "Resource not found";
            case "INVALID_INPUT" -> "Invalid request";
            case "IDEMPOTENCY_CONFLICT" -> "Request ID already used with different content";
            case "GENERATION_BUSY" -> "A response is already active";
            case "INVALID_STATE" -> "Operation is not allowed in this state";
            case "OWNER_STATE_INVALID" -> "Owner state requires operator repair";
            default -> "Request could not be completed";
        };
        return response(failure.status(), failure.code(), message, false);
    }

    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    ResponseEntity<Body> invalidInput() {
        return response(400, "INVALID_INPUT", "Invalid request", false);
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Body> databaseFailure(DataAccessException failure) {
        boolean unavailable = failure instanceof CannotGetJdbcConnectionException
                || failure instanceof TransientDataAccessResourceException
                || failure instanceof RecoverableDataAccessException;
        // Connection wrappers can also represent permanent credential/configuration errors.
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                String state = sql.getSQLState();
                if (!(state.startsWith("08") || state.equals("57P01")
                        || state.equals("57P02") || state.equals("57P03"))) {
                    return internalFailure(failure);
                }
                if (failure instanceof DataAccessResourceFailureException) unavailable = true;
            }
        }
        return unavailable ? response(503, "SERVICE_UNAVAILABLE", "Service temporarily unavailable", true)
                : internalFailure(failure);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Body> unexpected(Exception failure) {
        return internalFailure(failure);
    }

    private ResponseEntity<Body> internalFailure(Exception failure) {
        var result = response(500, "INTERNAL_ERROR", "An internal error occurred", false);
        // Original messages, causes and suppressed exceptions may contain request secrets.
        // Preserve the diagnostic location/type, never the unsafe throwable graph.
        var sanitized = new RuntimeException("Exception details suppressed");
        sanitized.setStackTrace(failure.getStackTrace());
        log.error("Server exception requestId={} type={}", result.getBody().requestId(),
                failure.getClass().getName(), sanitized);
        return result;
    }
}
