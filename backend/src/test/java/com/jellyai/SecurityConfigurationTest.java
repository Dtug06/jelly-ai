package com.jellyai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringJUnitConfig(SecurityConfigurationTest.TestConfiguration.class)
@WebAppConfiguration
@ActiveProfiles("local")
class SecurityConfigurationTest {
    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfiguration.class, Endpoints.class})
    static class TestConfiguration { }

    @RestController
    static class Endpoints {
        @GetMapping("/actuator/health") String health() { return "ok"; }
        @GetMapping("/private") String privateEndpoint() { return "private"; }
    }

    @Autowired WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach void setup() { mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build(); }
    @Test void healthIsPublic() throws Exception { mvc.perform(get("/actuator/health")).andExpect(status().isOk()); }
    @Test void otherEndpointsAreDenied() throws Exception { mvc.perform(get("/private")).andExpect(status().isForbidden()); }
    @Test void anonymousOwnerEndpointReturnsUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
    @Test void anonymousLogoutDeniesBeforeCsrf() throws Exception {
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
    @Test void anonymousConversationMutationsDenyBeforeCsrfAndFormat() throws Exception {
        for (String path : java.util.List.of("/api/v1/chat/turns", "/api/v1/chat/turns/not-a-uuid/retry", "/api/v1/chat/attempts/not-a-uuid/cancel")) {
            mvc.perform(post(path)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }
    @Test void anonymousAttemptObservationRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/chat/attempts/not-a-uuid")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
    @Test void authenticatedMutationsStillRequireCsrf() throws Exception {
        for (String path : java.util.List.of("/api/v1/chat/turns", "/api/v1/chat/turns/not-a-uuid/retry", "/api/v1/chat/attempts/not-a-uuid/cancel")) {
            mvc.perform(post(path).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("synthetic"))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        }
    }
    @Test void loginRequiresCsrf() throws Exception {
        mvc.perform(post("/api/v1/auth/login")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }
    @Test void localHttpExceptionDoesNotPermitRemoteClients() throws Exception {
        mvc.perform(get("/api/v1/csrf").with(request -> {
            request.setRemoteAddr("192.0.2.99");
            return request;
        })).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("HTTPS_REQUIRED"));
    }
}
