package com.topicmatching;

import static com.topicmatching.support.BrowserClient.setCookieHeaders;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import com.topicmatching.support.BrowserClient;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

/** The same context as in {@code ProductionSessionSettingsTests}: the prod profile on the test database. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "logging.structured.format.console=")
@ActiveProfiles({"prod", "test"})
class ProductionApiDocumentTests {

    @LocalServerPort
    private int port;

    @Autowired
    private UserService userService;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/swagger-config", "/swagger-ui.html",
            "/swagger-ui/index.html", "/webjars/swagger-ui/index.html"})
    @DisplayName("生产配置：登录后也不能访问接口文档和文档页面")
    void doesNotServeTheDocument(String path) {
        databaseCleaner.clean();
        userService.save("A001", "right-password", Role.ADMIN);
        BrowserClient client = new BrowserClient(port);
        // The session cookie is Secure, which the client would not send back over HTTP
        String session = setCookieHeaders(client.login("A001", "right-password"), "JSESSIONID").get(0).split(";")[0];

        assertThat(client.get(path, "Cookie", session).statusCode()).isEqualTo(404);
    }
}
