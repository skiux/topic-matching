package com.topicmatching.user;

import static com.topicmatching.support.BrowserClient.json;
import static com.topicmatching.support.BrowserClient.loginForm;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.session.SessionRegistry;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.BrowserClient;
import com.topicmatching.support.DatabaseCleaner;

/** Over real HTTP, because the sessions that a reset or a disabling ends exist in the container only. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class AdminUserApiTests {

    private static final String USERS = "/api/admin/users";

    @LocalServerPort
    private int port;

    @Autowired
    private UserService userService;

    @Autowired
    private SessionRegistry sessionRegistry;

    @Autowired
    private DuringLogin duringLogin;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private BrowserClient admin;
    private long adminId;
    private long teacherId;

    @BeforeEach
    void logInAsAdministrator() {
        databaseCleaner.clean();
        adminId = userService.save("admin", "admin-password", Role.ADMIN).getId();
        teacherId = userService.save("T001", "old-password", Role.TEACHER).getId();
        jdbcTemplate.update("DELETE FROM operation_log");
        admin = loggedIn("admin", "admin-password");
    }

    @AfterEach
    void doNothingDuringLogin() {
        duringLogin.action = () -> { };
    }

    @Test
    @DisplayName("查询账号：按用户名排序并分页，可按角色和部分用户名筛选，不含密码")
    void listsAccounts() {
        userService.save("T002", "password", Role.TEACHER);
        userService.save("S001", "password", Role.STUDENT);

        HttpResponse<String> all = admin.get(USERS);
        assertThat(all.statusCode()).isEqualTo(200);
        assertThat(usernames(all)).containsExactly("admin", "S001", "T001", "T002");
        assertThat(BrowserClient.<Map<String, Object>>json(all, "$.items[2]"))
                .containsOnlyKeys("id", "username", "role", "enabled", "createdAt")
                .containsEntry("role", "TEACHER").containsEntry("enabled", true);

        HttpResponse<String> lastPage = admin.get(USERS + "?page=2&size=3");
        assertThat(usernames(lastPage)).containsExactly("T002");
        assertThat(BrowserClient.<Integer>json(lastPage, "$.total")).isEqualTo(4);

        HttpResponse<String> filtered = admin.get(USERS + "?role=TEACHER&username=t0&size=1");
        assertThat(usernames(filtered)).containsExactly("T001");
        assertThat(BrowserClient.<Integer>json(filtered, "$.total")).isEqualTo(2);
        assertThat(usernames(admin.get(USERS + "?username=%25"))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"page=0, page", "size=0, size", "size=101, size", "page=x, page", "role=BOSS, role"})
    @DisplayName("查询参数不合法：400 VALIDATION_FAILED，errors 指出字段")
    void validatesTheQuery(String query, String field) {
        HttpResponse<String> response = admin.get(USERS + "?" + query);

        assertRejected(response, ErrorCode.VALIDATION_FAILED);
        assertThat(BrowserClient.<List<String>>json(response, "$.errors[*].field")).containsExactly(field);
    }

    @Test
    @DisplayName("AC-52 新建管理员：返回一次随机密码，可以用它登录；写入流水")
    void createsAnAdministrator() {
        HttpResponse<String> response = admin.post(USERS, "{\"username\": \" second-admin \"}");

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(BrowserClient.<Map<String, Object>>json(response, "$.user"))
                .containsEntry("username", "second-admin").containsEntry("role", "ADMIN")
                .containsEntry("enabled", true);
        loggedIn("second-admin", json(response, "$.password"));
        assertThat(log()).containsExactly(
                Map.of("actor_id", adminId, "action", "CREATE_ACCOUNT", "entity_type", "ACCOUNT",
                        "entity_id", BrowserClient.<Integer>json(response, "$.user.id").longValue(),
                        "states", "- -> {\"role\": \"ADMIN\", \"enabled\": true}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"t001", " ", "123456789012345678901234567890123456789012345678901"})
    @DisplayName("用户名与已有账号重复（不区分大小写）、为空或超过 50 字：400 VALIDATION_FAILED，errors 指出字段")
    void validatesTheUsername(String username) {
        HttpResponse<String> response = admin.post(USERS, "{\"username\": \"" + username + "\"}");

        assertRejected(response, ErrorCode.VALIDATION_FAILED);
        assertThat(BrowserClient.<List<String>>json(response, "$.errors[*].field")).containsExactly("username");
        assertThat(userService.countByRole(Role.ADMIN)).isOne();
        assertThat(log()).isEmpty();
    }

    @Test
    @DisplayName("AC-52 重置密码：旧密码登录失败，新密码登录成功；写入流水")
    void resetsThePassword() {
        HttpResponse<String> response = admin.post(USERS + "/" + teacherId + "/reset-password", "");

        assertThat(response.statusCode()).isEqualTo(200);
        assertRejected(new BrowserClient(port).login("T001", "old-password"), ErrorCode.UNAUTHENTICATED);
        loggedIn("T001", json(response, "$.password"));
        assertThat(log()).containsExactly(logEntry("RESET_PASSWORD", "- -> -"));
    }

    @Test
    @DisplayName("重置密码后，该用户在所有浏览器中的会话都失效，其他用户不受影响；重新登录后可以继续使用")
    void resetEndsAllSessionsOfTheUser() {
        BrowserClient first = loggedIn("T001", "old-password");
        BrowserClient second = loggedIn("t001", "old-password");
        assertThat(first.get("/api/auth/me").statusCode()).as("Several sessions of one user").isEqualTo(200);

        String password = json(admin.post(USERS + "/" + teacherId + "/reset-password", ""), "$.password");

        assertRejected(first.get("/api/batches"), ErrorCode.UNAUTHENTICATED);
        assertRejected(first.get("/api/batches"), ErrorCode.UNAUTHENTICATED);
        assertRejected(second.get("/api/auth/me"), ErrorCode.UNAUTHENTICATED);
        assertThat(admin.get("/api/auth/me").statusCode()).isEqualTo(200);

        assertThat(first.login("T001", password).statusCode()).isEqualTo(200);
        assertThat(first.get("/api/batches").statusCode()).isEqualTo(200);
        assertThat(first.get("/api/batches").statusCode()).isEqualTo(200);
        assertRejected(second.get("/api/auth/me"), ErrorCode.UNAUTHENTICATED);
    }

    @Test
    @DisplayName("重置密码后，浏览器不先发其他请求、直接带着旧会话登录：成功，新会话有效")
    void logsInAgainWithTheCookieOfAnEndedSession() {
        BrowserClient browser = loggedIn("T001", "old-password");
        String password = json(admin.post(USERS + "/" + teacherId + "/reset-password", ""), "$.password");

        assertThat(browser.postForm("/api/auth/login", loginForm("T001", password), browser.csrfToken()).statusCode())
                .isEqualTo(200);
        assertThat(browser.get("/api/auth/me").statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-52 停用账号：会话的下一次请求和登录都返回 401；账号和已有的流水保留，写入流水")
    void disablesAnAccount() {
        String password = json(admin.post(USERS + "/" + teacherId + "/reset-password", ""), "$.password");
        BrowserClient first = loggedIn("T001", password);
        BrowserClient second = loggedIn("T001", password);

        HttpResponse<String> response = admin.post(USERS + "/" + teacherId + "/disable", "");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(BrowserClient.<Boolean>json(response, "$.enabled")).isFalse();
        assertRejected(first.get("/api/auth/me"), ErrorCode.UNAUTHENTICATED);
        assertRejected(second.get("/api/batches"), ErrorCode.UNAUTHENTICATED);
        assertRejected(first.login("T001", password), ErrorCode.UNAUTHENTICATED);
        assertThat(userService.get(teacherId).isEnabled()).isFalse();
        assertThat(log()).containsExactly(logEntry("RESET_PASSWORD", "- -> -"),
                logEntry("DISABLE_ACCOUNT", "{\"enabled\": true} -> {\"enabled\": false}"));
    }

    @Test
    @DisplayName("重复停用：同一管理员得到 200，不新增流水；其他管理员得到 409 INVALID_STATE_TRANSITION")
    void disablesOnlyOnce() {
        userService.save("other-admin", "password", Role.ADMIN);
        String path = USERS + "/" + teacherId + "/disable";
        HttpResponse<String> first = admin.post(path, "");
        int entries = log().size();

        HttpResponse<String> repeated = admin.post(path, "");

        assertThat(repeated.statusCode()).isEqualTo(200);
        assertThat(repeated.body()).isEqualTo(first.body());
        assertRejected(loggedIn("other-admin", "password").post(path, ""), ErrorCode.INVALID_STATE_TRANSITION);
        assertThat(log()).hasSize(entries);
    }

    @Test
    @DisplayName("管理员不能停用自己：403 ACCESS_DENIED，账号和会话不变")
    void cannotDisableTheOwnAccount() {
        assertRejected(admin.post(USERS + "/" + adminId + "/disable", ""), ErrorCode.ACCESS_DENIED);

        assertThat(admin.get(USERS).statusCode()).isEqualTo(200);
        assertThat(userService.get(adminId).isEnabled()).isTrue();
        assertThat(log()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"reset-password", "disable"})
    @DisplayName("账号不存在：404 NOT_FOUND")
    void unknownAccount(String action) {
        assertRejected(admin.post(USERS + "/0/" + action, ""), ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("AC-22 教师不能查询和管理账号：403 ACCESS_DENIED")
    void onlyAdministratorsManageAccounts() {
        BrowserClient teacher = loggedIn("T001", "old-password");

        assertRejected(teacher.get(USERS), ErrorCode.ACCESS_DENIED);
        assertRejected(teacher.post(USERS, "{\"username\": \"mine\"}"), ErrorCode.ACCESS_DENIED);
        assertRejected(teacher.post(USERS + "/" + adminId + "/reset-password", ""), ErrorCode.ACCESS_DENIED);
        assertRejected(teacher.post(USERS + "/" + adminId + "/disable", ""), ErrorCode.ACCESS_DENIED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"reset-password", "disable"})
    @DisplayName("登录校验完旧密码后，账号才被重置或停用：登录失败，不留下会话")
    void changeDuringALogin(String action) {
        duringLogin.action = () -> {
            duringLogin.action = () -> { };
            assertThat(admin.post(USERS + "/" + teacherId + "/" + action, "").statusCode()).isEqualTo(200);
        };
        BrowserClient teacher = new BrowserClient(port);

        assertRejected(teacher.login("T001", "old-password"), ErrorCode.UNAUTHENTICATED);

        assertRejected(teacher.get("/api/auth/me"), ErrorCode.UNAUTHENTICATED);
    }

    @Test
    @DisplayName("退出后，会话不再留在登记表中")
    void logoutRemovesTheSessionFromTheRegistry() {
        BrowserClient teacher = loggedIn("T001", "old-password");
        String session = teacher.cookie("JSESSIONID");
        assertThat(sessionRegistry.getSessionInformation(session)).isNotNull();

        teacher.logout();

        assertThat(sessionRegistry.getSessionInformation(session)).isNull();
    }

    @Test
    @DisplayName("AC-52 生成的密码不出现在应用日志和业务流水中")
    void passwordsAreNotLogged(CapturedOutput output) {
        HttpResponse<String> created = admin.post(USERS, "{\"username\": \"second-admin\"}");
        HttpResponse<String> reset = admin.post(USERS + "/" + teacherId + "/reset-password", "");
        List<String> passwords = List.of(json(created, "$.password"), json(reset, "$.password"));
        loggedIn("second-admin", passwords.get(0));
        loggedIn("T001", passwords.get(1));

        String businessLog = jdbcTemplate.queryForList("SELECT * FROM operation_log").toString();
        assertThat(businessLog).contains("CREATE_ACCOUNT", "RESET_PASSWORD").doesNotContain("bcrypt");
        assertThat(passwords).allSatisfy(password -> {
            assertThat(password).hasSize(PasswordGenerator.LENGTH);
            assertThat(output.toString()).doesNotContain(password);
            assertThat(businessLog).doesNotContain(password);
            // Spring MVC logs response objects at debug level
            assertThat(new NewPasswordResponse(null, password).toString()).doesNotContain(password);
        });
    }

    private BrowserClient loggedIn(String username, String password) {
        BrowserClient browser = new BrowserClient(port);
        assertThat(browser.login(username, password).statusCode()).isEqualTo(200);
        // The login has replaced the CSRF token
        browser.get("/api/auth/me");
        return browser;
    }

    private static List<String> usernames(HttpResponse<String> response) {
        return json(response, "$.items[*].username");
    }

    private Map<String, Object> logEntry(String action, String states) {
        return Map.of("actor_id", adminId, "action", action, "entity_type", "ACCOUNT", "entity_id", teacherId,
                "states", states);
    }

    private List<Map<String, Object>> log() {
        return jdbcTemplate.queryForList("""
                SELECT actor_id, action, entity_type, entity_id,
                       CONCAT(COALESCE(before_state, '-'), ' -> ', COALESCE(after_state, '-')) AS states
                FROM operation_log ORDER BY id
                """);
    }

    private static void assertRejected(HttpResponse<String> response, ErrorCode code) {
        assertThat(response.statusCode()).isEqualTo(code.status().value());
        assertThat(BrowserClient.<String>json(response, "$.code")).isEqualTo(code.name());
    }

    /** Runs an action after the password of a login has been checked and before its session is registered. */
    @TestConfiguration(proxyBeanMethods = false)
    static class DuringLogin {

        private volatile Runnable action = () -> { };

        @EventListener
        void passwordChecked(AuthenticationSuccessEvent event) {
            action.run();
        }
    }
}
