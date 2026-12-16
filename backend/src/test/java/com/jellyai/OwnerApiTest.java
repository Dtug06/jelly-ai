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
