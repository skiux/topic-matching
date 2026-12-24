package com.topicmatching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;
import com.topicmatching.user.Role;

/** Every endpoint and who may not call it (section 2 of the requirements specification). */
@SpringBootTest
@AutoConfigureMockMvc
class EndpointPermissionTests {

    /** Outside of the areas of the roles: for everybody who is logged in. */
    private static final Set<String> SHARED = Set.of("GET /api/auth/me", "GET /api/batches",
            "GET /api/publications", "GET /api/publications/{id}");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private record Endpoint(HttpMethod method, String path) {

        /** Null if it is outside of the areas. */
        Role role() {
            return Arrays.stream(Role.values())
                    .filter(role -> path.startsWith("/api/" + role.name().toLowerCase(Locale.ROOT) + "/"))
                    .findFirst().orElse(null);
        }

        @Override
        public String toString() {
            return method + " " + path;
        }
    }

    /** A request for an object that belongs to somebody else or is hidden from the user. */
    private record ForeignRequest(String username, String endpoint, long id, String content, ErrorCode expected) {
    }

    @BeforeEach
    void clean() {
        databaseCleaner.clean();
    }

    @Test
    @DisplayName("AC-44 全部接口：未登录返回 401 UNAUTHENTICATED")
    void requireALogin() {
        assertThat(endpoints()).hasSizeGreaterThan(70).allSatisfy(endpoint ->
                assertRejected(send(endpoint, anonymous(), 1, "{}"), ErrorCode.UNAUTHENTICATED));
    }

    @Test
    @DisplayName("AC-22、AC-75 ③ 全部接口：其他角色返回 403 ACCESS_DENIED，数据不变；角色区域以外的接口须在本测试中登记")
    void belongToOneRole() {
        Object before = testData.businessRows();
        assertThat(endpoints().stream().filter(endpoint -> endpoint.role() == null).map(Endpoint::toString))
                .containsExactlyInAnyOrderElementsOf(SHARED);
        assertThat(endpoints()).filteredOn(endpoint -> endpoint.role() != null).allSatisfy(endpoint ->
                assertThat(Role.values()).filteredOn(role -> role != endpoint.role()).allSatisfy(role ->
                        assertRejected(send(endpoint, user("someone").roles(role.name()), 1, "{}"),
                                ErrorCode.ACCESS_DENIED)));
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-22 学生和教师的接口中带 ID 的：对他人的或看不到的对象，返回 403 或 404，数据不变；新接口须在本测试中登记")
    void refuseForeignObjects() {
        long batchId = testData.batch();
        long roundId = testData.dualSelectionRound(batchId, 1);
        testData.stage(roundId, "FILLING");
        long major = testData.major("计算机");
        long otherMajor = testData.major("数学");
        long owner = testData.student("S001", major);
        testData.participant(batchId, owner);
        testData.participant(batchId, testData.student("S002", otherMajor));
        testData.student("S003", major);
        long teacher = testData.teacher("T001");
        testData.teacherQuota(batchId, teacher, 5);
        testData.teacherQuota(batchId, testData.teacher("T002"), 5);
        long topic = testData.topic(batchId, teacher, 1, major);
        long application = testData.application(roundId, owner, topic, 1, "SUBMITTED", null);
        long admission = testData.admission(testData.application(roundId, owner,
                testData.topic(batchId, teacher, 1, major), 2, "ADMITTED", null), "PENDING");
        jdbcTemplate.update("""
                INSERT INTO publication (batch_id, round_id, version_no, content_snapshot, published_at, publisher_id)
                VALUES (?, ?, 1, '{}', NOW(3), ?)
                """, batchId, roundId, testData.admin("root-admin"));
        long publication = jdbcTemplate.queryForObject("SELECT id FROM publication", Long.class);
        String topicRequest = "{\"title\": \"题目\", \"eligibleMajorIds\": [%d], \"capacity\": 1}".formatted(major);
        String order = "{\"applicationIds\": [%d]}".formatted(application);

        List<ForeignRequest> requests = List.of(
                new ForeignRequest("S002", "POST /api/student/admissions/{id}/confirm", admission, "",
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("S002", "POST /api/student/admissions/{id}/decline", admission, "",
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("S002", "POST /api/student/applications/{id}/withdraw", application, "",
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("S002", "PUT /api/student/rounds/{id}/application-order", roundId, order,
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("S002", "GET /api/student/topics/{id}", topic, "", ErrorCode.NOT_FOUND),
                new ForeignRequest("S003", "GET /api/student/topics/{id}", topic, "", ErrorCode.ACCESS_DENIED),
                new ForeignRequest("T002", "POST /api/teacher/applications/{id}/admit", application, "",
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("T002", "POST /api/teacher/applications/{id}/return", application, "{}",
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("T002", "PUT /api/teacher/topics/{id}", topic, topicRequest,
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("T002", "POST /api/teacher/topics/{id}/submit", topic, "",
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("T002", "POST /api/teacher/topics/{id}/withdraw", topic, "",
                        ErrorCode.ACCESS_DENIED),
                new ForeignRequest("S003", "GET /api/publications/{id}", publication, "", ErrorCode.ACCESS_DENIED));
        List<Endpoint> withId = endpoints().stream()
                .filter(endpoint -> endpoint.role() != Role.ADMIN && endpoint.path().contains("{")).toList();
        Object before = testData.businessRows();

        assertThat(requests.stream().map(ForeignRequest::endpoint).distinct())
                .containsExactlyInAnyOrderElementsOf(withId.stream().map(Endpoint::toString).toList());
        assertThat(requests).allSatisfy(request -> {
            Endpoint endpoint = withId.stream().filter(candidate -> candidate.toString().equals(request.endpoint()))
                    .findFirst().orElseThrow();
            assertRejected(send(endpoint, user(accounts.loadUserByUsername(request.username())), request.id(),
                    request.content()), request.expected());
        });
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    private List<Endpoint> endpoints() {
        return requestMappingHandlerMapping.getHandlerMethods().entrySet().stream()
                .filter(entry -> entry.getValue().getBeanType().getPackageName().startsWith("com.topicmatching"))
                .flatMap(entry -> entry.getKey().getPatternValues().stream()
                        .filter(path -> path.startsWith("/api/"))
                        .flatMap(path -> entry.getKey().getMethodsCondition().getMethods().stream()
                                .map(method -> new Endpoint(method.asHttpMethod(), path))))
                .toList();
    }

    private MvcTestResult send(Endpoint endpoint, RequestPostProcessor user, long id, String content) {
        return mvc.method(endpoint.method()).uri(endpoint.path().replaceAll("\\{\\w+}", String.valueOf(id)))
                .with(user).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(content).exchange();
    }

    private static void assertRejected(MvcTestResult result, ErrorCode code) {
        assertThat(result).hasStatus(code.status()).bodyJson().extractingPath("$.code").isEqualTo(code.name());
    }
}
