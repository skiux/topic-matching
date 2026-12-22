package com.topicmatching.auth;

import static com.topicmatching.support.BrowserClient.setCookieHeaders;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.topicmatching.support.BrowserClient;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

import jakarta.servlet.ServletContext;

/** The web settings of the prod profile on the test database: the test profile comes last and replaces the data source. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        // Keeps the text log format, because the logging configuration is shared by all tests of a run
        properties = "logging.structured.format.console=")
@ActiveProfiles({"prod", "test"})
class ProductionSessionSettingsTests {

    @LocalServerPort
    private int port;

    @Autowired
    private ServletContext servletContext;

    @Autowired
    private UserService userService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("AC-84 ① 生产配置：会话 cookie 带 Secure、HttpOnly 和 SameSite=Lax")
    void sessionCookieIsSecure() {
        jdbcTemplate.update("DELETE FROM sys_user");
        userService.save("T001", "right-password", Role.TEACHER);

        HttpResponse<String> response = new BrowserClient(port).login("T001", "right-password");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(setCookieHeaders(response, "JSESSIONID")).singleElement().asString()
                .contains("; Secure").contains("; HttpOnly").contains("; SameSite=Lax");
    }

    @Test
    @DisplayName("AC-84 ② 生产配置：会话空闲超时为 30 分钟")
    void sessionTimesOutAfterThirtyMinutes() {
        assertThat(servletContext.getSessionTimeout()).isEqualTo(30);
    }

    @Test
    @DisplayName("生产配置：按 X-Forwarded-Proto 识别 HTTPS 请求，CSRF cookie 带 Secure")
    void trustsTheSchemeForwardedByNginx() {
        HttpResponse<String> response =
                new BrowserClient(port).get("/api/auth/me", "X-Forwarded-Proto", "https");

        assertThat(setCookieHeaders(response, "XSRF-TOKEN")).singleElement().asString().contains("; Secure");
    }
}
