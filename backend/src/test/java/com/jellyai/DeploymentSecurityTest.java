package com.jellyai;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(SecurityConfigurationTest.TestConfiguration.class)
@WebAppConfiguration
class DeploymentSecurityTest {
    @Autowired WebApplicationContext context;

    @Test void deploymentRejectsHttpEvenFromLoopbackAndIgnoresForwardedHeader() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(get("/api/v1/me").header("X-Forwarded-Proto", "https"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("HTTPS_REQUIRED"));
        mvc.perform(get("/api/v1/me").secure(true))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}
