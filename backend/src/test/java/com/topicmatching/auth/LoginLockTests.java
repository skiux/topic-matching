package com.topicmatching.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.jayway.jsonpath.JsonPath;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.SettableClock;
import com.topicmatching.user.Role;
import com.topicmatching.user.UserService;

/** An account is locked for an address after five failed logins (decision 0019, item 16). */
@SpringBootTest
@AutoConfigureMockMvc
class LoginLockTests {

    private static final String HERE = "10.0.0.1";
    private static final String ELSEWHERE = "10.0.0.2";

    @TestConfiguration
    static class StoppedClock {

        @Bean
        @Primary
        SettableClock settableClock() {
            return new SettableClock();
        }
    }

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private SettableClock clock;

    @Autowired
    private UserService userService;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void createAccounts() {
        databaseCleaner.clean();
        // Later than the locks of the tests before
        clock.set(clock.instant().plus(Duration.ofHours(1)));
        userService.save("T001", "right-password", Role.TEACHER);
        userService.save("T002", "right-password", Role.TEACHER);
    }

    @Test
    @DisplayName("AC-47 第 5 次失败后的 15 分钟内，密码正确也返回 429 LOGIN_LOCKED；其他 IP 和其他账号不受影响，15 分钟后可以登录")
    void locksTheAccountForTheAddress() {
        Instant start = clock.instant();
        fail("T001", 4);
        clock.set(start.plusSeconds(60));
        fail("T001", 1);

        assertThat(login("T001", "right-password", HERE)).isEqualTo("LOGIN_LOCKED");
        assertThat(login("T001", "wrong", HERE)).isEqualTo("LOGIN_LOCKED");
        assertThat(login("T001", "right-password", ELSEWHERE)).isEqualTo("ok");
        assertThat(login("T002", "right-password", HERE)).isEqualTo("ok");

        // The lock begins with the fifth failure, and further attempts do not make it longer
        clock.set(start.plusSeconds(60).plus(Duration.ofMinutes(15)).minusMillis(1));
        assertThat(login("T001", "right-password", HERE)).isEqualTo("LOGIN_LOCKED");
        clock.set(start.plusSeconds(60).plus(Duration.ofMinutes(15)));
        assertThat(login("T001", "right-password", HERE)).isEqualTo("ok");
    }

    @Test
    @DisplayName("AC-47 登录成功后计数清零：失败 4 次、成功 1 次、再失败 4 次不会锁定")
    void aLoginForgetsTheFailures() {
        fail("T001", 4);
        assertThat(login("T001", "right-password", HERE)).isEqualTo("ok");
        fail("T001", 4);

        assertThat(login("T001", "right-password", HERE)).isEqualTo("ok");
    }

    @Test
    @DisplayName("AC-83 不存在的用户名同样锁定；数据库视为同一账号的写法（大小写、全角）合并计数")
    void doesNotTellWhetherTheAccountExists() {
        fail("nobody", 5);
        assertThat(login("nobody", "wrong", HERE)).isEqualTo("LOGIN_LOCKED");

        fail("T001", 2);
        fail("t001", 2);
        fail("Ｔ001", 1);
        assertThat(login("T001", "right-password", HERE)).isEqualTo("LOGIN_LOCKED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/auth/login", "/api/auth/%6Cogin"})
    @DisplayName("AC-47 用户名前后的空白和控制字符、登录地址的编码都不影响计数")
    void countsEveryWayToSendALogin(URI uri) {
        for (String username : List.of("T001", " T001", "T001\t", "\u0001T001", "T001\u0002")) {
            assertThat(login(uri, username, "wrong", HERE)).isEqualTo("UNAUTHENTICATED");
        }

        assertThat(login(uri, "T001", "right-password", HERE)).isEqualTo("LOGIN_LOCKED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"T\u200b001", "T\u00ad001", "T\u0001001", "T00\u0661"})
    @DisplayName("数据库视为同一账号、而计数视为不同的写法（零宽字符、控制字符、其他文字的数字）不能登录，因此不能用来增加尝试次数")
    void refusesSpellingsThatWouldNotBeCounted(String username) {
        assertThat(userService.getByUsername(username)).isPresent();

        assertThat(login(username, "right-password", HERE)).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    @DisplayName("同时到达的多次尝试也只有 5 次会校验密码")
    void countsAttemptsAtTheSameMoment() throws Exception {
        Callable<String> attempt = () -> login("T001", "wrong", HERE);

        List<String> results = Race.run(Collections.nCopies(12, attempt)).stream().map(Race.Outcome::value).toList();

        assertThat(results).filteredOn("UNAUTHENTICATED"::equals).hasSize(5);
        assertThat(results).filteredOn("LOGIN_LOCKED"::equals).hasSize(7);
    }

    private void fail(String username, int times) {
        for (int i = 0; i < times; i++) {
            assertThat(login(username, "wrong", HERE)).isEqualTo("UNAUTHENTICATED");
        }
    }

    private String login(String username, String password, String address) {
        return login(URI.create("/api/auth/login"), username, password, address);
    }

    /** {@code ok} or the error code. */
    private String login(URI uri, String username, String password, String address) {
        MockHttpServletResponse response = mvc.post().uri(uri).with(csrf()).with(request -> {
            request.setRemoteAddr(address);
            return request;
        }).param("username", username).param("password", password).exchange().getResponse();
        if (response.getStatus() == HttpStatus.OK.value()) {
            return "ok";
        }
        String code = JsonPath.read(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8), "$.code");
        assertThat(response.getStatus()).isEqualTo(ErrorCode.valueOf(code).status().value());
        return code;
    }
}
