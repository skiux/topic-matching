package com.topicmatching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

@SpringBootTest
@AutoConfigureMockMvc
class StudentApplicationApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long batchId;
    private long roundId;
    private long teacherId;
    private long majorId;
    private long topicId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        testData.stage(roundId, "FILLING");
        jdbcTemplate.update("UPDATE round_stage SET end_at = '2099-01-01'");
        testData.participant(batchId, testData.student("S001", majorId));
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        topicId = testData.topic(batchId, teacherId, 1, majorId);
    }

    @Test
    @DisplayName("学生提交志愿：201，返回保存后的志愿；重复提交返回 409 DUPLICATE_APPLICATION")
    void submitsAnApplication() {
        String request = "{\"roundId\": %d, \"topicId\": %d, \"applyReason\": \"感兴趣\"}".formatted(roundId, topicId);

        MvcTestResult first = submitAs("S001", request);
        MvcTestResult second = submitAs("S001", request);

        assertThat(first).hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                {"roundId": %d, "topicId": %d, "preferenceRank": 1, "status": "SUBMITTED", "applyReason": "感兴趣"}
                """.formatted(roundId, topicId));
        assertThat(first).bodyJson().extractingPath("$.submittedAt").asString().endsWith("Z");
        assertRejected(second, HttpStatus.CONFLICT, "DUPLICATE_APPLICATION");
    }

    @Test
    @DisplayName("缺少题目或理由超过 500 字：400 VALIDATION_FAILED，errors 指出字段")
    void validatesTheRequest() {
        MvcTestResult result = submitAs("S001",
                "{\"roundId\": %d, \"applyReason\": \"%s\"}".formatted(roundId, "长".repeat(501)));

        assertRejected(result, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactlyInAnyOrder("topicId", "applyReason");
    }

    @Test
    @DisplayName("AC-22 教师不能提交志愿：403 ACCESS_DENIED")
    void onlyStudentsSubmit() {
        assertRejected(submitAs("T001", "{\"roundId\": %d, \"topicId\": %d}".formatted(roundId, topicId)),
                HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    @Test
    @DisplayName("本人的志愿：最近一轮在前，填报期内按顺序显示名次，已撤回的排在本轮最后；同时返回当前轮次")
    void listsTheApplications() {
        long returnedTopic = topic("数据库");
        testData.application(testData.dualSelectionRound(batchId, 0), studentId(), returnedTopic, 1, "RETURNED",
                "TEACHER");
        jdbcTemplate.update("UPDATE application SET reason_text = '人数已满'");
        long withdrawn = submit("S001", topicId);
        long second = submit("S001", topic("编译器"));
        long third = submit("S001", topic("操作系统"));
        post("S001", "/applications/" + withdrawn + "/withdraw", "");

        MvcTestResult result = getAs("S001", "/api/student/applications?batchId=" + batchId);

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"round": {"id": %d, "roundNo": 1, "stage": "FILLING", "stageEndAt": "2099-01-01T00:00:00Z",
                           "preferenceLimit": 3, "activeApplications": 2, "unavailableReason": null},
                 "applications": [
                  {"id": %d, "roundNo": 1, "topicTitle": "编译器", "teacherName": "教师 T001", "preferenceRank": 1,
                   "status": "SUBMITTED", "reasonCode": null, "reasonText": null, "applyReason": null},
                  {"id": %d, "roundNo": 1, "topicTitle": "操作系统", "preferenceRank": 2, "status": "SUBMITTED"},
                  {"id": %d, "roundNo": 1, "topicId": %d, "status": "WITHDRAWN"},
                  {"roundNo": 0, "topicId": %d, "topicTitle": "数据库", "preferenceRank": 1, "status": "RETURNED",
                   "reasonCode": "TEACHER", "reasonText": "人数已满"}]}
                """.formatted(roundId, second, third, withdrawn, topicId, returnedTopic));
        assertThat(result).bodyJson().extractingPath("$.applications").asArray().hasSize(4);
    }

    @Test
    @DisplayName("第一轮填报开始前：没有轮次和志愿；不在参与名单中：403；缺少批次：400")
    void listsNothingBeforeTheFirstRound() {
        jdbcTemplate.update("UPDATE selection_round SET stage = NULL, status = 'NOT_STARTED'");
        testData.student("S002", majorId);

        assertThat(getAs("S001", "/api/student/applications?batchId=" + batchId)).hasStatusOk().bodyJson()
                .isStrictlyEqualTo("{\"round\": null, \"applications\": []}");
        assertRejected(getAs("S002", "/api/student/applications?batchId=" + batchId), HttpStatus.FORBIDDEN,
                "ACCESS_DENIED");
        assertRejected(getAs("S001", "/api/student/applications"), HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
    }

    @Test
    @DisplayName("AC-28、AC-59 撤回志愿，保存顺序：返回保存后的志愿；填报的时间窗结束后返回 409 STAGE_CLOSED")
    void withdrawsAndOrders() {
        long first = submit("S001", topicId);
        long second = submit("S001", topic("编译器"));
        long third = submit("S001", topic("操作系统"));

        assertThat(post("S001", "/applications/" + third + "/withdraw", "")).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("WITHDRAWN");
        assertThat(order("S001", second + ", " + first)).hasStatusOk().bodyJson()
                .extractingPath("$[*].id").asArray().containsExactly((int) second, (int) first);

        testData.endTime(roundId);
        assertRejected(post("S001", "/applications/" + first + "/withdraw", ""), HttpStatus.CONFLICT, "STAGE_CLOSED");
        assertRejected(order("S001", first + ", " + second), HttpStatus.CONFLICT, "STAGE_CLOSED");
    }

    @Test
    @DisplayName("AC-22 撤回或排列他人的志愿：403 ACCESS_DENIED，数据不变；列表中没有他人的志愿")
    void keepsTheApplicationsOfOthersApart() {
        testData.participant(batchId, testData.student("S002", majorId));
        long applicationId = submit("S001", topicId);
        Object before = testData.businessRows();

        assertRejected(post("S002", "/applications/" + applicationId + "/withdraw", ""), HttpStatus.FORBIDDEN,
                "ACCESS_DENIED");
        assertRejected(order("S002", "" + applicationId), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertThat(getAs("S002", "/api/student/applications?batchId=" + batchId)).bodyJson()
                .extractingPath("$.applications").asArray().isEmpty();
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("保存顺序的请求：缺少列表、含空值或超过 3 个：400 VALIDATION_FAILED")
    void validatesTheOrder() {
        for (String ids : new String[] {"null", "1, 2, 3, 4"}) {
            assertRejected(order("S001", ids), HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        }
        assertRejected(put("S001", "{}"), HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
    }

    private long topic(String title) {
        long id = testData.topic(batchId, teacherId, 1, majorId);
        jdbcTemplate.update("UPDATE topic SET title = ? WHERE id = ?", title, id);
        return id;
    }

    private long studentId() {
        return jdbcTemplate.queryForObject("SELECT id FROM student WHERE student_no = 'S001'", Long.class);
    }

    /** Returns the id of the application. */
    private long submit(String username, long topic) {
        MvcTestResult result = submitAs(username, "{\"roundId\": %d, \"topicId\": %d}".formatted(roundId, topic));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM application", Long.class);
    }

    private MvcTestResult submitAs(String username, String request) {
        return post(username, "/applications", request);
    }

    private MvcTestResult order(String username, String ids) {
        return put(username, "{\"applicationIds\": [" + ids + "]}");
    }

    private MvcTestResult put(String username, String request) {
        return mvc.put().uri("/api/student/rounds/" + roundId + "/application-order")
                .with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }

    private MvcTestResult post(String username, String path, String request) {
        return mvc.post().uri("/api/student" + path).with(user(accounts.loadUserByUsername(username)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }

    private MvcTestResult getAs(String username, String uri) {
        return mvc.get().uri(uri).with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
