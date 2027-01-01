package com.jellyai;

import com.jellyai.account.Accounts;
import com.jellyai.conversation.Timelines;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class OwnerApi {
    private final Accounts accounts;
    private final Timelines timelines;
    private final LoginThrottle throttle;
    private final HttpSessionCsrfTokenRepository csrfTokens;
    private final HttpSessionSecurityContextRepository contexts;
    private final boolean secureCookie;
    private final int inactivitySeconds;

    OwnerApi(Accounts accounts, Timelines timelines, LoginThrottle throttle,
             HttpSessionCsrfTokenRepository csrfTokens, HttpSessionSecurityContextRepository contexts,
             @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookie,
             @Value("${server.servlet.session.timeout:60m}") Duration inactivity) {
        this.accounts = accounts;
        this.timelines = timelines;
        this.throttle = throttle;
        this.csrfTokens = csrfTokens;
        this.contexts = contexts;
        this.secureCookie = secureCookie;
        inactivitySeconds = Math.toIntExact(inactivity.toSeconds());
        if (inactivitySeconds < 1) throw new IllegalArgumentException("Invalid session timeout");
    }

    @GetMapping("/csrf")
    ResponseEntity<Csrf> csrf(CsrfToken token) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new Csrf(token.getHeaderName(), token.getToken()));
    }

    @PostMapping("/auth/login")
    ResponseEntity<?> login(@RequestBody Credentials body, HttpServletRequest request, HttpServletResponse response) {
        if (body == null) throw new IllegalArgumentException("Invalid credentials input");
        String username = Accounts.normalizeUsername(body.username());
        Accounts.validatePassword(body.password());
        var outcome = throttle.attempt(username, request.getRemoteAddr(),
                () -> accounts.authenticate(username, body.password()));
        if (outcome.retryAfterSeconds() > 0) {
            var error = ApiErrors.response(429, "RATE_LIMIT", "Too many login attempts", true);
            return ResponseEntity.status(429).headers(error.getHeaders())
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(outcome.retryAfterSeconds())).body(error.getBody());
        }
        if (outcome.owner() == null) {
            return ApiErrors.response(401, "UNAUTHENTICATED", "Invalid credentials", false);
        }
        request.getSession().setMaxInactiveInterval(inactivitySeconds);
        synchronized (request.getSession()) { request.changeSessionId(); }
        csrfTokens.saveToken(null, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(outcome.owner(), null, List.of()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    @PostMapping("/auth/logout")
    ResponseEntity<Void> logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) synchronized (session) { session.invalidate(); }
        SecurityContextHolder.clearContext();
        var cookie = ResponseCookie.from("JSESSIONID", "").path("/").httpOnly(true)
                .sameSite("Lax").secure(secureCookie).maxAge(0).build();
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, cookie.toString()).build();
    }

    @GetMapping("/me")
    ResponseEntity<?> me(Authentication authentication) {
        UUID owner = (UUID) authentication.getPrincipal();
        var identity = accounts.identity(owner);
        return identity.isPresent() && timelines.existsFor(owner)
                ? ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(identity.get())
                : inconsistentOwner();
    }

    @GetMapping("/chat/messages")
    ResponseEntity<?> history(Authentication authentication, @RequestParam(defaultValue = "20") String limit,
                              @RequestParam(required = false) String before) {
        if (!limit.matches("[1-9]|[1-4][0-9]|50")) {
            throw new IllegalArgumentException("Invalid history query");
        }
        UUID owner = (UUID) authentication.getPrincipal();
        if (accounts.identity(owner).isEmpty() || !timelines.existsFor(owner)) return inconsistentOwner();
        var page = timelines.history(owner, Integer.parseInt(limit), before);
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(new History(page.items(),page.nextCursor()));
    }

    private ResponseEntity<ApiErrors.Body> inconsistentOwner() {
        return ApiErrors.response(503, "OWNER_STATE_INVALID", "Owner state requires operator repair", false);
    }

    record Credentials(String username, String password) {}
    record Csrf(String headerName, String token) {}
    record History(List<Timelines.Item> items, String nextCursor) {}
}
