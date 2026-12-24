package com.topicmatching.auth;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.session.SessionInformationExpiredEvent;
import org.springframework.stereotype.Component;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ProblemDetailWriter;
import com.topicmatching.common.error.ProblemDetails;
import com.topicmatching.user.UserService;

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

    private static final String WRONG_CREDENTIALS = "用户名或密码错误";
    private static final String NOT_LOGGED_IN = "未登录或登录已失效";

    private final UserService userService;
    private final LoginAttempts loginAttempts;
    private final JsonMapper jsonMapper;
    private final ProblemDetailWriter problemDetailWriter;

    void loginSucceeded(HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        CurrentUser user = (CurrentUser) authentication.getPrincipal();
        // Reset or disabled after the password was checked: SessionService may have been too early for this session
        if (!userService.get(user.getId()).getUpdatedAt().equals(user.getUpdatedAt())) {
            request.getSession().invalidate();
            reject(request, response, ErrorCode.UNAUTHENTICATED, WRONG_CREDENTIALS);
            return;
        }
        loginAttempts.forget(usernameOf(request), request.getRemoteAddr());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), CurrentUserResponse.of(user));
    }

    /** The same answer for an unknown user name, a wrong password and a disabled account (AC-83). */
    void loginFailed(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        if (ex instanceof InternalAuthenticationServiceException) {
            // The account could not be read, for example because the database is down; the filter has logged the cause
            loginAttempts.takeBack(usernameOf(request), request.getRemoteAddr());
            reject(request, response, ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.title());
        } else {
            reject(request, response, ErrorCode.UNAUTHENTICATED, WRONG_CREDENTIALS);
        }
    }

    /** The same for an unknown user name, too. */
    void loginLocked(HttpServletRequest request, HttpServletResponse response) throws IOException {
        reject(request, response, ErrorCode.LOGIN_LOCKED,
                "连续登录失败次数过多，请在 " + LoginAttempts.DURATION.toMinutes() + " 分钟后重试");
    }

    void notLoggedIn(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        reject(request, response, ErrorCode.UNAUTHENTICATED, NOT_LOGGED_IN);
    }

    /** The first request of a session after {@link SessionService} has ended it. */
    void sessionEnded(SessionInformationExpiredEvent event) throws IOException {
        reject(event.getRequest(), event.getResponse(), ErrorCode.UNAUTHENTICATED, NOT_LOGGED_IN);
    }

    void accessDenied(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        reject(request, response, ErrorCode.ACCESS_DENIED, ErrorCode.ACCESS_DENIED.title());
    }

    /** As Spring Security reads it. */
    static String usernameOf(HttpServletRequest request) {
        String username = request.getParameter("username");
        return username == null ? "" : username.strip();
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, ErrorCode code, String detail)
            throws IOException {
        log.info("{} {} rejected: {}", request.getMethod(), request.getRequestURI(), code);
        problemDetailWriter.write(response, ProblemDetails.of(code, detail));
    }
}
