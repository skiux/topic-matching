package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

@SpringBootTest
@AutoConfigureMockMvc
class AdminBatchApiTests {

    private static final String BATCHES = "/api/admin/batches";
    private static final String VALID_ROUNDS = """
            {"dualSelectionRounds": [{"preferenceLimit": 1, "defaultApplicationLimit": 4}],
             "allocationRound": {"preferenceLimit": 2, "defaultApplicationLimit": null}}
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private BatchService batchService;

    @Autowired
    private BatchMapper batchMapper;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long admin;

    @BeforeEach
    void createAccounts() {
        databaseCleaner.clean();
        admin = testData.admin("root-admin");
        testData.teacher("T001");
    }

    @Test
    @DisplayName("AC-01 管理员按默认值建立批次：201，返回草稿、轮次和各阶段的时间窗")
    void createsABatch() {
        MvcTestResult result = send(HttpMethod.POST, BATCHES,
                "{\"name\": \"2027 届\", \"topicReviewStartAt\": \"2027-03-01T09:00:00+08:00\"}");

        assertThat(result).hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                {"name": "2027 届", "status": "DRAFT", "currentStage": null, "rounds": [
                  {"roundNo": 1, "type": "DUAL_SELECTION", "status": "NOT_STARTED", "stage": null,
                   "preferenceLimit": 3, "defaultApplicationLimit": 6},
                  {"roundNo": 2, "type": "DUAL_SELECTION", "status": "NOT_STARTED", "stage": null,
                   "preferenceLimit": 3, "defaultApplicationLimit": 6},
                  {"roundNo": 3, "type": "ALLOCATION", "status": "NOT_STARTED", "stage": null,
                   "preferenceLimit": 3, "defaultApplicationLimit": null}]}
                """);
        assertThat(result).bodyJson().extractingPath("$.stages").asArray().hasSize(12);
        assertThat(result).bodyJson().extractingPath("$.stages[0]").asMap()
                .containsEntry("roundNo", null).containsEntry("stage", "TOPIC_REVIEW")
                .containsEntry("startAt", "2027-03-01T01:00:00Z").containsEntry("endAt", "2027-03-08T01:00:00Z");
    }

    @Test
    @DisplayName("修改轮次、启动、查询：返回新的配置和当前阶段")
    void configuresAndStartsABatch() {
        String batch = BATCHES + "/" + createDraft();

        assertThat(send(HttpMethod.PUT, batch + "/rounds", VALID_ROUNDS)).hasStatusOk()
                .bodyJson().extractingPath("$.stages[*].stage").asArray().containsExactly(
                        "TOPIC_REVIEW", "FILLING", "PROCESSING_1", "CONFIRMING", "PREF_FILLING");
        assertThat(send(HttpMethod.POST, batch + "/start", "")).hasStatusOk();
        assertThat(send(HttpMethod.POST, batch + "/start", "")).hasStatusOk();

        assertThat(send(HttpMethod.GET, batch, "")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"status": "IN_PROGRESS", "currentStage": {"roundNo": null, "stage": "TOPIC_REVIEW"}, "rounds": [
                  {"roundNo": 1, "preferenceLimit": 1, "defaultApplicationLimit": 4},
                  {"roundNo": 2, "type": "ALLOCATION", "preferenceLimit": 2}]}
                """);
    }

    @Test
    @DisplayName("AC-55 ③ 延长当前阶段：返回新的时间窗；不填原因 400 VALIDATION_FAILED，教师 403，数据不变")
    void extendsAStage() {
        long id = createDraft();
        batchService.start(id, admin);
        String path = BATCHES + "/" + id + "/extend-stage";
        String request = """
                {"stage": {"stage": "TOPIC_REVIEW"}, "endAt": "2098-01-01T00:00:00Z", "reason": "%s"}
                """;

        Object before = testData.businessRows();
        assertRejected(send(HttpMethod.POST, path, request.formatted(" ")), HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED");
        assertRejected(sendAs("T001", HttpMethod.POST, path, request.formatted("原因")), HttpStatus.FORBIDDEN,
                "ACCESS_DENIED");
        assertThat(testData.businessRows()).isEqualTo(before);

        assertThat(send(HttpMethod.POST, path, request.formatted("题目较多"))).hasStatusOk().bodyJson()
                .extractingPath("$.stages[0].endAt").isEqualTo("2098-01-01T00:00:00Z");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 4})
    @DisplayName("AC-01 双选轮数为 0 或 4：400 VALIDATION_FAILED，errors 指出字段，不建立批次")
    void rejectsOtherNumbersOfRounds(int rounds) {
        MvcTestResult result = send(HttpMethod.POST, BATCHES, """
                {"name": "2027 届", "topicReviewStartAt": "2027-03-01T01:00:00Z", "dualSelectionRoundCount": %d}
                """.formatted(rounds));

        assertRejected(result, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactly("dualSelectionRoundCount");
        assertThat(batchMapper.selectAll()).isEmpty();
    }

    @Test
    @DisplayName("AC-01 K 超出 1–3、没有双选轮、时间窗缺少结束时间或重叠：400 VALIDATION_FAILED，配置不变")
    void validatesTheRounds() {
        long batchId = createDraft();
        Object before = testData.businessRows();
        String rounds = BATCHES + "/" + batchId + "/rounds";

        MvcTestResult invalid = send(HttpMethod.PUT, rounds, """
                {"dualSelectionRounds": [{"preferenceLimit": 4, "defaultApplicationLimit": 0}],
                 "allocationRound": {}, "stages": [{"stage": "TOPIC_REVIEW", "startAt": "2027-03-01T01:00:00Z"}]}
                """);
        assertRejected(invalid, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(invalid).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactlyInAnyOrder(
                "dualSelectionRounds[0].preferenceLimit", "dualSelectionRounds[0].defaultApplicationLimit",
                "allocationRound.preferenceLimit", "stages[0].endAt");

        assertRejected(send(HttpMethod.PUT, rounds, """
                {"dualSelectionRounds": [], "allocationRound": {"preferenceLimit": 3}}
                """), HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");

        MvcTestResult overlapping = send(HttpMethod.PUT, rounds, """
                {"dualSelectionRounds": [{"preferenceLimit": 1, "defaultApplicationLimit": 6}],
                 "allocationRound": {"preferenceLimit": 3},
                 "stages": [
                   {"stage": "TOPIC_REVIEW", "startAt": "2027-03-01T01:00:00Z", "endAt": "2027-03-08T01:00:00Z"},
                   {"roundNo": 1, "stage": "FILLING",
                    "startAt": "2027-03-07T01:00:00Z", "endAt": "2027-03-10T01:00:00Z"},
                   {"roundNo": 1, "stage": "PROCESSING_1",
                    "startAt": "2027-03-10T01:00:00Z", "endAt": "2027-03-12T01:00:00Z"},
                   {"roundNo": 1, "stage": "CONFIRMING",
                    "startAt": "2027-03-12T01:00:00Z", "endAt": "2027-03-14T01:00:00Z"},
                   {"roundNo": 2, "stage": "PREF_FILLING",
                    "startAt": "2027-03-14T01:00:00Z", "endAt": "2027-03-16T01:00:00Z"}]}
                """);
        assertRejected(overlapping, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(overlapping).bodyJson().extractingPath("$.detail")
                .isEqualTo("第 1 轮填报的开始时间不能早于上一阶段的结束时间");
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("批次不存在：查询、修改和启动都返回 404 NOT_FOUND")
    void rejectsAnUnknownBatch() {
        String unknown = BATCHES + "/" + (createDraft() + 1);

        assertRejected(send(HttpMethod.GET, unknown, ""), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertRejected(send(HttpMethod.PUT, unknown + "/rounds", VALID_ROUNDS), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertRejected(send(HttpMethod.POST, unknown + "/start", ""), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    @DisplayName("AC-22 教师不能查询或启动批次配置：403 ACCESS_DENIED")
    void onlyAdministratorsConfigureBatches() {
        String batch = BATCHES + "/" + createDraft();

        assertRejected(sendAs("T001", HttpMethod.GET, batch, ""), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertRejected(sendAs("T001", HttpMethod.POST, batch + "/start", ""), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    private long createDraft() {
        return batchService.save("2027 届", 2, Instant.parse("2027-03-01T01:00:00Z"), admin).batch().getId();
    }

    private MvcTestResult send(HttpMethod method, String path, String body) {
        return sendAs("root-admin", method, path, body);
    }

    private MvcTestResult sendAs(String username, HttpMethod method, String path, String body) {
        return mvc.method(method).uri(path).with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
