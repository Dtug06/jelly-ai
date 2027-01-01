package com.jellyai;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class SecurityConfiguration {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment) throws Exception {
        boolean local = environment.acceptsProfiles(Profiles.of("local"));
        return http
                .securityContext(config -> config.securityContextRepository(sessionContexts()))
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens()))
                .addFilterBefore((request, response, chain) -> {
                    var httpRequest = (HttpServletRequest) request;
                    var httpResponse = (jakarta.servlet.http.HttpServletResponse) response;
                    if (httpRequest.getRequestURI().startsWith("/api/v1/") && !httpRequest.isSecure()
                            && !(local && isLoopback(httpRequest.getRemoteAddr()))) {
                        ApiErrors.write(httpResponse, 403, "HTTPS_REQUIRED", "HTTPS required");
                        return;
                    }
                    var authentication = SecurityContextHolder.getContext().getAuthentication();
                    if ((("POST".equals(httpRequest.getMethod()) && isProtectedMutation(httpRequest.getRequestURI()))
                            || ("PATCH".equals(httpRequest.getMethod()) && httpRequest.getRequestURI().equals("/api/v1/settings")))
                            && (authentication == null || authentication instanceof AnonymousAuthenticationToken
                                || !authentication.isAuthenticated())) {
                        ApiErrors.write(httpResponse, 401, "UNAUTHENTICATED", "Authentication required");
                        return;
                    }
                    chain.doFilter(request, response);
                }, CsrfFilter.class)
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) -> {
                            String path = request.getRequestURI();
                            if (path.equals("/api/v1/memory-jobs") || path.matches("/api/v1/memory-jobs/[^/]+") || path.equals("/api/v1/me") || path.equals("/api/v1/chat/messages")
                                    || path.equals("/api/v1/settings/memory") || path.equals("/api/v1/settings")
                                    || path.matches("/api/v1/chat/attempts/[^/]+(?:/events)?")) {
                                ApiErrors.write(response, 401, "UNAUTHENTICATED", "Authentication required");
                            } else {
                                ApiErrors.write(response, 403, "FORBIDDEN", "Access denied");
                            }
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            if (exception instanceof CsrfException) {
                                ApiErrors.write(response, 403, "CSRF_INVALID", "Invalid CSRF token");
                            } else {
                                ApiErrors.write(response, 403, "FORBIDDEN", "Access denied");
                            }
                        }))
                .authorizeHttpRequests(auth -> {
                    if(environment.matchesProfiles("synthetic-memory") &&
                       environment.containsProperty("jelly.privacy.journal") &&
                       environment.containsProperty("jelly.privacy.watermark")){
                        if(environment.getProperty("jelly.s3.offline",Boolean.class,false))
                            auth.requestMatchers(HttpMethod.GET,"/api/v1/chat/attempts/*/events").authenticated();
                        auth.requestMatchers(HttpMethod.GET,"/api/v1/settings","/api/v1/chat/messages/*/memory-source",
                                "/api/v1/privacy/operations/*","/api/v1/memories","/api/v1/memories/*").authenticated()
                            .requestMatchers(HttpMethod.PATCH,"/api/v1/settings","/api/v1/settings/memory","/api/v1/memory-blocks/*","/api/v1/memories/*").authenticated()
                            .requestMatchers(HttpMethod.POST,"/api/v1/privacy/consents","/api/v1/memories/remember",
                                "/api/v1/privacy/preview","/api/v1/privacy/apply","/api/v1/memory-jobs/*/cancel").authenticated();
                    }
                    auth
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/api/v1/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/me", "/api/v1/settings/memory", "/api/v1/chat/messages", "/api/v1/chat/attempts/*", "/api/v1/memory-jobs", "/api/v1/memory-jobs/*").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout", "/api/v1/chat/turns",
                                "/api/v1/chat/turns/*/retry", "/api/v1/chat/attempts/*/cancel").authenticated()
                        .anyRequest().denyAll();
                })
                .build();
    }

    @Bean
    HttpSessionCsrfTokenRepository csrfTokens() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    HttpSessionSecurityContextRepository sessionContexts() {
        return new HttpSessionSecurityContextRepository();
    }

    private static boolean isProtectedMutation(String path) {
        return path.equals("/api/v1/auth/logout") || path.equals("/api/v1/chat/turns")
                || path.matches("/api/v1/chat/turns/[^/]+/retry")
                || path.matches("/api/v1/chat/attempts/[^/]+/cancel");
    }

    private boolean isLoopback(String address) {
        return address.equals("127.0.0.1") || address.equals("::1") || address.equals("0:0:0:0:0:0:0:1");
    }
}
