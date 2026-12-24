package com.topicmatching.auth;

import java.io.IOException;

import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Refuses the login while the account is locked for the address, even with the right password (AC-47). Not a bean,
 * because Spring Boot would also run it outside of the security filter chain.
 */
@RequiredArgsConstructor
class LoginLockFilter extends OncePerRequestFilter {

    private final LoginAttempts loginAttempts;
    private final SecurityResponses responses;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !HttpMethod.POST.matches(request.getMethod())
                || !SecurityConfig.LOGIN_URL.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (loginAttempts.begin(SecurityResponses.usernameOf(request), request.getRemoteAddr())) {
            chain.doFilter(request, response);
        } else {
            responses.loginLocked(request, response);
        }
    }
}
