package com.jellyai;

import com.jellyai.account.Accounts;
import com.jellyai.conversation.Timelines;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OwnerApiTest {
    @Test void memoryFlags() throws Exception {
        UUID owner = UUID.randomUUID();
        var policies = new com.jellyai.account.OwnerPolicies(null) {
            @Override public Optional<Flags> flags(UUID principal) {
                assertEquals(owner,principal);
                return Optional.of(new Flags(true,false,7));
            }
        };
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new MemorySettingsApi(policies,new com.jellyai.account.OwnerFence())).build();
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/settings/memory")
                .principal(UsernamePasswordAuthenticationToken.authenticated(owner,null,List.of()));
        var result = mvc.perform(request).andReturn().getResponse();
        assertEquals(200,result.getStatus());
        assertEquals("no-store",result.getHeader("Cache-Control"));
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        assertEquals(mapper.readTree("{\"autoEnabled\":true,\"recallEnabled\":false,\"version\":7}"),
                mapper.readTree(result.getContentAsString()));
    }
    @Test
    void meRejectsIncompleteOwnerWithoutRepairingTimeline() {
        var accounts = mock(Accounts.class);
        var timelines = mock(Timelines.class);
        UUID owner = UUID.randomUUID();
        when(accounts.identity(owner)).thenReturn(Optional.of(new Accounts.Identity("Synthetic", 1)));
        when(timelines.existsFor(owner)).thenReturn(false);
        var api = new OwnerApi(accounts, timelines,
                new LoginThrottle(5, Duration.ofMinutes(15), Duration.ofMinutes(15), Clock.systemUTC()),
                new HttpSessionCsrfTokenRepository(), new HttpSessionSecurityContextRepository(),
                false, Duration.ofMinutes(60));
        var result = api.me(UsernamePasswordAuthenticationToken.authenticated(owner, null, List.of()));
        assertEquals(503, result.getStatusCode().value());
        assertEquals("OWNER_STATE_INVALID", ((ApiErrors.Body) result.getBody()).code());
        verify(timelines, never()).createFor(any());
    }
}
