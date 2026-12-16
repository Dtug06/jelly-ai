package com.jellyai;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.core.read.ListAppender;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.*;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApiErrorsTest {
    @RestController static class Failures {
        RuntimeException failure;
        @GetMapping("/fixture/error") String fail() { throw failure; }
    }
    private MockMvc mvc(RuntimeException failure) {
        var controller = new Failures();
        controller.failure = failure;
        return MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new ApiErrors()).build();
    }
    @Test void schemaAndIntegrityFailuresAreNotRetryable() throws Exception {
        for (var failure : new RuntimeException[] {
                new BadSqlGrammarException("private SQL", "SELECT private_table", new SQLException("private detail", "42P01")),
                new DataIntegrityViolationException("private constraint"),
                new NonTransientDataAccessResourceException("private schema"),
                new CannotGetJdbcConnectionException("private config", new SQLException("private password", "28P01"))}) {
            mvc(failure).perform(get("/fixture/error")).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                    .andExpect(jsonPath("$.retryable").value(false))
                    .andExpect(jsonPath("$.message").value("An internal error occurred"))
                    .andExpect(header().string("Cache-Control", "no-store"));
        }
    }
    @Test void connectionFailuresRemainRetryable() throws Exception {
        for (var failure : new RuntimeException[] {
                new CannotGetJdbcConnectionException("unavailable", new SQLException("refused", "08001")),
                new DataAccessResourceFailureException("connection lost", new SQLException("terminated", "08006")),
                new TransientDataAccessResourceException("connection unavailable")}) {
            mvc(failure).perform(get("/fixture/error")).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                    .andExpect(jsonPath("$.retryable").value(true));
        }
    }
    @Test void unexpectedFailureIsSafeAndCorrelatedWithoutSecretDetails() throws Exception {
        String secret = "synthetic-sensitive-marker";
        var failure = new IllegalStateException(secret, new RuntimeException(secret));
        failure.addSuppressed(new RuntimeException(secret));
        Logger logger = (Logger) LoggerFactory.getLogger(ApiErrors.class);
        var events = new ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        events.start(); logger.addAppender(events);
        try {
            var response = mvc(failure).perform(get("/fixture/error").header("Cookie", secret)
                    .header("X-CSRF-TOKEN", secret).content(secret))
                    .andExpect(status().isInternalServerError())
                    .andExpect(content().contentTypeCompatibleWith("application/json"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                    .andExpect(jsonPath("$.message").value("An internal error occurred"))
                    .andExpect(jsonPath("$.retryable").value(false))
                    .andExpect(jsonPath("$.requestId").isNotEmpty()).andReturn().getResponse();
            String body = response.getContentAsString();
            assertFalse(body.contains(secret));
            assertEquals(1, events.list.size());
            var event = events.list.getFirst();
            assertTrue(body.contains(event.getArgumentArray()[0].toString()));
            assertFalse(event.getFormattedMessage().contains(secret));
            assertNotNull(event.getThrowableProxy());
            assertFalse(event.getThrowableProxy().getMessage().contains(secret));
            assertNull(event.getThrowableProxy().getCause());
            assertEquals(0, event.getThrowableProxy().getSuppressed().length);
        } finally { logger.detachAppender(events); events.stop(); }
    }
    @Test void specificInputHandlerStillPrecedesFallback() throws Exception {
        mvc(new IllegalArgumentException("private input")).perform(get("/fixture/error"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
}
