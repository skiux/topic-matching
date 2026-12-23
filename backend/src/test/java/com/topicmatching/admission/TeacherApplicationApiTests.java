package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.application.ApplicationService;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** The student S001 has applied for a topic of the teacher T001 in the first processing stage. */
@SpringBootTest
@AutoConfigureMockMvc
class TeacherApplicationApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long batchId;
    private long roundId;
    private long teacherId;
    private long studentId;
    private long topicId;
    private long applicationId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        studentId = testData.student("S001", majorId);
        testData.participant(batchId, studentId);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        testData.teacher("T002");
        topicId = testData.topic(batchId, teacherId, 1, majorId);
        testData.stage(roundId, "FILLING");
        applicationId = applicationService.save(testData.studentUser(studentId), roundId, topicId, null).getId();
        testData.stage(roundId, "PROCESSING_1");
        jdbcTemplate.update("UPDATE round_stage SET end_at = '2099-01-01'");
    }

    @Test
    @DisplayName("FR-09 本人题目的申请：学生的学号、姓名、专业、班级、简介和申请理由，志愿序号和状态；本人名额和题目余量")
    void listsTheApplications() {
        jdbcTemplate.update("UPDATE student SET profile = '熟悉 Java'");
        jdbcTemplate.update("UPDATE application SET apply_reason = '感兴趣', submitted_at = '2026-03-01'");

        assertThat(listAs("T001", "")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"round": {"roundNo": 1, "stage": "PROCESSING_1", "stageEndAt": "2099-01-01T00:00:00Z",
                           "processedRank": 1, "open": true},
                 "quota": 5, "quotaOccupied": 0,
                 "topics": [{"id": %d, "title": "题目", "capacity": 1, "occupied": 0}],
                 "applications": {"total": 1, "items": [
                  {"id": %d, "roundNo": 1, "topicId": %d, "topicTitle": "题目", "preferenceRank": 1,
                   "status": "SUBMITTED", "reasonCode": null, "reasonText": null, "applyReason": "感兴趣",
                   "submittedAt": "2026-03-01T00:00:00Z", "studentNo": "S001", "studentName": "学生 S001",
                   "majorName": "计算机", "className": "一班", "studentProfile": "熟悉 Java", "decidable": true,
                   "placeError": null}]}}
                """.formatted(topicId, applicationId, topicId));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            TOPIC_QUOTA_EXHAUSTED   | UPDATE topic SET occupied = capacity
            MAJOR_QUOTA_EXHAUSTED   | UPDATE topic_major_quota SET occupied = effective_quota
            TEACHER_QUOTA_EXHAUSTED | UPDATE teacher_quota SET occupied = capacity
            """)
    @DisplayName("BR-09 名额不足时标注原因，与录取时的错误码一致")
    void showsWhyThereIsNoPlace(String code, String situation) {
        jdbcTemplate.update(situation);

        assertThat(listAs("T001", "")).bodyJson().extractingPath("$.applications.items[0].placeError")
                .isEqualTo(code);
        assertRejected(postAs("T001", "admit", ""), HttpStatus.CONFLICT, code);
    }

    @Test
    @DisplayName("BR-16 只看本段可处理的：志愿序号与分段一致、仍为 SUBMITTED、学生未匹配；已撤回的志愿不返回")
    void showsWhatCanBeDecided() {
        long otherTopic = testData.topic(batchId, teacherId, 1, majorId);
        long matched = participant("S002");
        long second = participant("S003");
        testData.application(roundId, matched, topicId, 1, "SUBMITTED", null);
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MATCHED' WHERE student_id = ?", matched);
        testData.application(roundId, second, topicId, 2, "SUBMITTED", null);
        testData.application(roundId, second, otherTopic, 1, "RETURNED", "TEACHER");
        testData.application(roundId, participant("S004"), topicId, 1, "WITHDRAWN", null);

        assertThat(listAs("T001", "")).bodyJson().extractingPath("$.applications.items[*].studentNo").asArray()
                .containsExactly("S001", "S002", "S003", "S003");
        assertThat(listAs("T001", "&topicId=" + otherTopic)).bodyJson()
                .extractingPath("$.applications.items[*].status").asArray().containsExactly("RETURNED");
        assertThat(listAs("T001", "&size=3&page=2")).bodyJson().isLenientlyEqualTo(
                "{\"applications\": {\"total\": 4, \"items\": [{\"studentNo\": \"S003\", \"decidable\": false}]}}");
        assertThat(listAs("T001", "&decidableOnly=true")).bodyJson().isLenientlyEqualTo(
                "{\"applications\": {\"total\": 1, \"items\": [{\"studentNo\": \"S001\", \"decidable\": true}]}}");

        testData.stage(roundId, "PROCESSING_2");
        assertThat(listAs("T001", "&decidableOnly=true")).bodyJson().isLenientlyEqualTo("""
                {"round": {"stage": "PROCESSING_2", "processedRank": 2, "open": true},
                 "applications": {"total": 1, "items": [{"studentNo": "S003", "preferenceRank": 2}]}}
                """);
        testData.endTime(roundId);
        assertThat(listAs("T001", "")).bodyJson().extractingPath("$.round.open").isEqualTo(false);
        testData.stage(roundId, "CONFIRMING");
        assertThat(listAs("T001", "&decidableOnly=true")).bodyJson().isLenientlyEqualTo(
                "{\"round\": {\"processedRank\": 0, \"open\": false}, \"applications\": {\"total\": 0}}");
    }

    @Test
    @DisplayName("决策 0019 第 4 条 调剂志愿在任何时候都不返回")
    void hidesPreferencesForTheAllocation() {
        testData.stage(roundId, "CLOSED");
        long allocationRound = testData.allocationRound(batchId, 2);
        testData.stage(allocationRound, "PREF_FILLING");
        testData.application(allocationRound, participant("S002"), topicId, 1, "SUBMITTED", null);

        assertThat(listAs("T001", "")).bodyJson().isLenientlyEqualTo(
                "{\"round\": {\"stage\": \"PREF_FILLING\", \"open\": false}, \"applications\": {\"total\": 1}}");
    }

    @Test
    @DisplayName("AC-30 按他人的题目查询、在本批次没有名额：403 ACCESS_DENIED，响应体不含申请数据；第一轮开始前 round 为空")
    void refusesTheApplicationsOfOthers() {
        testData.teacherQuota(batchId, testData.teacher("T003"), 1);

        for (String[] request : new String[][] {{"T003", "&topicId=" + topicId}, {"T002", ""}, {"S001", ""}}) {
            MvcTestResult result = listAs(request[0], request[1]);
            assertRejected(result, HttpStatus.FORBIDDEN, "ACCESS_DENIED");
            assertThat(result).bodyText().doesNotContain("S001", "applications\":");
        }
        assertRejected(listAs("T001", "&topicId=0"), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertThat(listAs("T003", "")).hasStatusOk().bodyJson().extractingPath("$.applications.total").isEqualTo(0);

        jdbcTemplate.update("UPDATE selection_round SET stage = NULL, status = 'NOT_STARTED'");
        assertThat(listAs("T003", "")).bodyJson().extractingPath("$.round").isNull();
    }

    @Test
    @DisplayName("AC-63 ③ 录取到本人题目的学生：待确认和已生效的，含来源；已结束的录取和他人的题目不返回")
    void listsTheAdmissions() {
        assertThat(postAs("T001", "admit", "")).hasStatusOk();
        long assigned = testData.admission(
                testData.application(roundId, participant("S002"), topicId, 1, "CONFIRMED", null), "EFFECTIVE");
        jdbcTemplate.update("""
                UPDATE admission SET source = 'MANUAL', application_id = NULL, round_id = NULL WHERE id = ?
                """, assigned);
        testData.admission(testData.application(roundId, participant("S003"), topicId, 1, "CANCELLED", null),
                "CANCELLED");
        testData.teacherQuota(batchId, testData.teacher("T003"), 1);

        assertThat(admissionsAs("T001")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                [{"topicId": %d, "topicTitle": "题目", "studentNo": "S001", "studentName": "学生 S001",
                  "majorName": "计算机", "className": "一班", "source": "DUAL_SELECTION", "roundNo": 1,
                  "status": "PENDING"},
                 {"studentNo": "S002", "source": "MANUAL", "roundNo": null, "status": "EFFECTIVE"}]
                """.formatted(topicId));
        assertThat(admissionsAs("T003")).hasStatusOk().bodyJson().isStrictlyEqualTo("[]");
        assertRejected(admissionsAs("T002"), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    @Test
    @DisplayName("教师录取：200，返回待确认的录取；之后退回：409 INVALID_STATE_TRANSITION")
    void admits() {
        assertThat(postAs("T001", "admit", "")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"topicId": %d, "applicationId": %d, "source": "DUAL_SELECTION", "status": "PENDING",
                 "decidedAt": null}
                """.formatted(topicId, applicationId));
        assertRejected(postAs("T001", "return", "{}"), HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION");
    }

    @Test
    @DisplayName("教师退回：理由可以不填，最多 500 字")
    void returnsToTheStudent() {
        assertRejected(postAs("T001", "return", "{\"reason\": \"" + "长".repeat(501) + "\"}"),
                HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(postAs("T001", "return", "{\"reason\": null}")).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("RETURNED");
    }

    @Test
    @DisplayName("AC-22 其他教师和学生不能录取或退回：403 ACCESS_DENIED，数据和流水不变")
    void refusesOthers() {
        Object before = testData.businessRows();

        for (String username : new String[] {"T002", "S001"}) {
            assertRejected(postAs(username, "admit", ""), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
            assertRejected(postAs(username, "return", "{}"), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        }
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    private long participant(String studentNo) {
        long id = testData.student(studentNo, majorId);
        testData.participant(batchId, id);
        return id;
    }

    private MvcTestResult listAs(String username, String parameters) {
        return getAs(username, "/api/teacher/applications?batchId=" + batchId + parameters);
    }

    private MvcTestResult admissionsAs(String username) {
        return getAs(username, "/api/teacher/admissions?batchId=" + batchId);
    }

    private MvcTestResult getAs(String username, String uri) {
        return mvc.get().uri(uri).with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private MvcTestResult postAs(String username, String action, String request) {
        return mvc.post().uri("/api/teacher/applications/" + applicationId + "/" + action)
                .with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
