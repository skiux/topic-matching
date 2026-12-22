package com.topicmatching.auth;

import static com.topicmatching.support.BrowserClient.json;
import static com.topicmatching.support.BrowserClient.loginForm;
import static com.topicmatching.support.BrowserClient.setCookieHeaders;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.BrowserClient;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;

/** Login, logout, CSRF and error responses over real HTTP, because cookies and error dispatches need a container. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class SessionAuthenticationTests {

    @LocalServerPort
    private int port;

    @Autowired
    private UserService userService;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private BrowserClient browser;

    @BeforeEach
    void createAccount() {
        databaseCleaner.clean();
        userService.save("T001", "right-password", Role.TEACHER);
        browser = new BrowserClient(port);
    }

    @Test
    @DisplayName("AC-44 未登录访问受保护接口：401 UNAUTHENTICATED，不重定向；下发 CSRF cookie，不创建会话")
    void anonymousRequestIsUnauthenticated() {
        HttpResponse<String> response = browser.get("/api/auth/me");

        assertProblem(response, ErrorCode.UNAUTHENTICATED);
        assertThat(response.headers().firstValue("Location")).isEmpty();
        assertThat(browser.csrfToken()).isNotBlank();
        assertThat(browser.cookie("JSESSIONID")).isNull();
    }

    @Test
    @DisplayName("AC-84 ① 登录成功：返回当前用户，会话 cookie 带 HttpOnly 和 SameSite=Lax")
    void loginOpensASession() {
        HttpResponse<String> response = browser.login("T001", "right-password");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(BrowserClient.<Map<String, Object>>json(response, "$"))
                .isEqualTo(Map.of("username", "T001", "role", "TEACHER"));
        assertThat(setCookieHeaders(response, "JSESSIONID")).singleElement().asString()
                .contains("; HttpOnly").contains("; SameSite=Lax").doesNotContain("; Secure");
        HttpResponse<String> me = browser.get("/api/auth/me");
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.body()).isEqualTo(response.body());
    }

    @Test
    @DisplayName("AC-83 用户名不存在、密码错误、账号停用：响应除 traceId 外相同")
    void failedLoginsAreIndistinguishable() {
        userService.save("T002", "right-password", Role.TEACHER);
        jdbcTemplate.update("UPDATE sys_user SET enabled = 0 WHERE username = 'T002'");

        List<Object> bodies = new ArrayList<>();
        for (String form : List.of(loginForm("nobody", "right-password"), loginForm("T001", "wrong-password"),
                loginForm("T002", "right-password"), "")) {
            browser.get("/api/auth/me");
            HttpResponse<String> response = browser.postForm("/api/auth/login", form, browser.csrfToken());
            assertProblem(response, ErrorCode.UNAUTHENTICATED);
            Map<String, Object> body = json(response, "$");
            body.remove("traceId");
            bodies.add(body);
        }

        assertThat(bodies).hasSize(4).containsOnly(bodies.get(0));
        assertThat(browser.get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("不带 CSRF 令牌的登录请求：403 ACCESS_DENIED")
    void loginWithoutCsrfTokenIsRejected() {
        browser.get("/api/auth/me");

        assertProblem(browser.postForm("/api/auth/login", loginForm("T001", "right-password"), null),
                ErrorCode.ACCESS_DENIED);
    }

    @Test
    @DisplayName("AC-82 已登录用户的写请求不带或带错 CSRF 令牌：403 ACCESS_DENIED，会话仍有效")
    void writeWithoutAValidCsrfTokenIsRejected() {
        browser.login("T001", "right-password");

        assertProblem(browser.postForm("/api/auth/logout", "", null), ErrorCode.ACCESS_DENIED);
        assertProblem(browser.postForm("/api/auth/logout", "", "not-the-token"), ErrorCode.ACCESS_DENIED);

        assertThat(browser.get("/api/auth/me").statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("退出：返回 204，原会话失效")
    void logoutEndsTheSession() {
        browser.login("T001", "right-password");
        String session = browser.cookie("JSESSIONID");

        assertThat(browser.logout().statusCode()).isEqualTo(204);

        assertProblem(browser.get("/api/auth/me"), ErrorCode.UNAUTHENTICATED);
        assertProblem(new BrowserClient(port).get("/api/auth/me", "Cookie", "JSESSIONID=" + session),
                ErrorCode.UNAUTHENTICATED);
    }

    @Test
    @DisplayName("健康检查公开，其他路径默认要求登录，没有框架自带的登录页")
    void onlyHealthIsPublic() {
        assertThat(browser.get("/actuator/health").statusCode()).isEqualTo(200);
        for (String path : List.of("/actuator/info", "/login", "/logout", "/api/no-such-path", "/")) {
            assertProblem(browser.get(path), ErrorCode.UNAUTHENTICATED);
        }
    }

    @Test
    @DisplayName("过滤器中的异常：未登录时也返回 500 INTERNAL_ERROR，日志有相同的 traceId")
    void failureInAFilterIsNotReportedAsUnauthenticated(CapturedOutput output) {
        HttpResponse<String> response = browser.get("/api/auth/me", "X-Fail", "true");

        assertProblem(response, ErrorCode.INTERNAL_ERROR);
        assertThat(response.body()).doesNotContain("filter failed");
        assertThat(output).contains("[" + json(response, "$.traceId") + "] ", "GET /api/auth/me failed");
    }

    @Test
    @DisplayName("被安全防火墙拒绝的路径：400 VALIDATION_FAILED，同样的错误体")
    void rejectedPathGetsTheSameErrorBody() {
        assertProblem(browser.get("/api//auth/me"), ErrorCode.VALIDATION_FAILED);
    }

    private static void assertProblem(HttpResponse<String> response, ErrorCode code) {
        assertThat(response.statusCode()).isEqualTo(code.status().value());
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(BrowserClient.<String>json(response, "$.code")).isEqualTo(code.name());
        assertThat(response.headers().firstValue("X-Trace-Id")).hasValue(json(response, "$.traceId"));
        assertThat(BrowserClient.<List<Object>>json(response, "$.errors")).isEmpty();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FailingFilterConfig {

        /** Fails before the security filter chain has run, so nobody is authenticated in the error dispatch. */
        @Bean
        FilterRegistrationBean<Filter> failingFilter() {
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>((request, response, chain) -> {
                if (((HttpServletRequest) request).getHeader("X-Fail") != null) {
                    throw new IllegalStateException("filter failed");
                }
                chain.doFilter(request, response);
            });
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
            return registration;
        }
    }
}
