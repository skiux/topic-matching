package com.topicmatching.auth;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ProblemDetailWriter;
import com.topicmatching.common.error.ProblemDetails;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/** The JSON responses of the security filter chain. */
@Slf4j
@Component
@RequiredArgsConstructor
class SecurityResponses {

    private final JsonMapper jsonMapper;
    private final ProblemDetailWriter problemDetailWriter;

    void loginSucceeded(HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(),
                CurrentUserResponse.of((CurrentUser) authentication.getPrincipal()));
    }

    /** The same answer for an unknown user name, a wrong password and a disabled account (AC-83). */
    void loginFailed(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        if (ex instanceof InternalAuthenticationServiceException) {
            // The account could not be read, for example because the database is down; the filter has logged the cause
            reject(request, response, ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.title());
        } else {
            reject(request, response, ErrorCode.UNAUTHENTICATED, "用户名或密码错误");
        }
    }

    void notLoggedIn(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        reject(request, response, ErrorCode.UNAUTHENTICATED, "未登录或登录已失效");
    }

    void accessDenied(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        reject(request, response, ErrorCode.ACCESS_DENIED, ErrorCode.ACCESS_DENIED.title());
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, ErrorCode code, String detail)
            throws IOException {
        log.info("{} {} rejected: {}", request.getMethod(), request.getRequestURI(), code);
        problemDetailWriter.write(response, ProblemDetails.of(code, detail));
    }
}
