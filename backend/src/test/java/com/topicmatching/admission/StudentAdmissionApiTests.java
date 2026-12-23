package com.topicmatching.admission;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.application.ApplicationService;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** The student S001 has been admitted to a topic of T001 and has not answered yet. */
@SpringBootTest
@AutoConfigureMockMvc
class StudentAdmissionApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private AdmissionService admissionService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long batchId;
    private long roundId;
    private long topicId;
    private long admissionId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        long studentId = testData.student("S001", majorId);
        testData.participant(batchId, studentId);
        long teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        topicId = testData.topic(batchId, teacherId, 1, majorId);
        testData.stage(roundId, "FILLING");
        long applicationId = applicationService.save(testData.studentUser(studentId), roundId, topicId, null).getId();
        testData.stage(roundId, "PROCESSING_1");
        admissionId = admissionService.admit(testData.teacherUser(teacherId), applicationId).getId();
        testData.stage(roundId, "CONFIRMING");
        jdbcTemplate.update("""
                UPDATE round_stage SET start_at = '2026-03-01', end_at = '2099-03-03' WHERE stage_type = 'CONFIRMING'
                """);
    }

    @Test
    @DisplayName("AC-63 ③、FR-13 本人的录取：题目、教师和联系方式、来源，待确认的带确认阶段的时间；他人看不到")
    void listsTheAdmissions() {
        jdbcTemplate.update("UPDATE teacher SET contact = 'A101'");
        testData.participant(batchId, testData.student("S002", majorId));
        testData.student("S003", majorId);

        assertThat(listAs("S001")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                [{"id": %d, "topicId": %d, "topicTitle": "题目", "teacherName": "教师 T001", "teacherContact": "A101",
                  "source": "DUAL_SELECTION", "roundNo": 1, "status": "PENDING", "decidedAt": null,
                  "confirmStartAt": "2026-03-01T00:00:00Z", "confirmEndAt": "2099-03-03T00:00:00Z",
                  "unavailableReason": null}]
                """.formatted(admissionId, topicId));
        assertThat(listAs("S002")).hasStatusOk().bodyJson().isStrictlyEqualTo("[]");
        assertRejected(listAs("S003"), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    @Test
    @DisplayName("不能确认的原因与请求的错误码一致：确认阶段开始前、时间已过、已经确认")
    void tellsWhyTheStudentCannotAnswer() {
        testData.stage(roundId, "PROCESSING_2");
        assertThatTheReasonIs("STAGE_CLOSED");

        testData.stage(roundId, "CONFIRMING");
        testData.endTime(roundId);
        assertThatTheReasonIs("CONFIRM_EXPIRED");

        jdbcTemplate.update("UPDATE round_stage SET end_at = '2099-03-03'");
        assertThat(postAs("S001", "confirm")).hasStatusOk().bodyJson().extractingPath("$.status")
                .isEqualTo("EFFECTIVE");
        assertThat(listAs("S001")).bodyJson().isLenientlyEqualTo("""
                [{"status": "EFFECTIVE", "confirmStartAt": null, "confirmEndAt": null,
                  "unavailableReason": "INVALID_STATE_TRANSITION"}]
                """);
        assertRejected(postAs("S001", "decline"), HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION");
    }

    @Test
    @DisplayName("AC-29 ① 结算时被取消的录取：列表中的原因与请求的错误码都是 CONFIRM_EXPIRED")
    void tellsThatASettledAdmissionHasExpired() {
        jdbcTemplate.update("UPDATE admission SET status = 'CANCELLED'");
        testData.stage(roundId, "CLOSED");

        assertThatTheReasonIs("CONFIRM_EXPIRED");
    }

    @Test
    @DisplayName("没有双选轮次的录取（人工指派）也列出，不能确认或拒绝")
    void listsAManualAssignment() {
        jdbcTemplate.update("""
                UPDATE admission SET source = 'MANUAL', status = 'EFFECTIVE', application_id = NULL, round_id = NULL
                """);

        assertThat(listAs("S001")).bodyJson().isLenientlyEqualTo("""
                [{"source": "MANUAL", "roundNo": null, "status": "EFFECTIVE",
                  "unavailableReason": "INVALID_STATE_TRANSITION"}]
                """);
        assertRejected(postAs("S001", "decline"), HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION");
    }

    @Test
    @DisplayName("AC-62 拒绝录取：200，返回已取消的录取；他人不能确认或拒绝：403")
    void declines() {
        testData.participant(batchId, testData.student("S002", majorId));

        assertRejected(postAs("S002", "confirm"), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertRejected(postAs("S002", "decline"), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertThat(postAs("S001", "decline")).hasStatusOk().bodyJson().extractingPath("$.status")
                .isEqualTo("CANCELLED");
    }

    private void assertThatTheReasonIs(String code) {
        assertThat(listAs("S001")).bodyJson().extractingPath("$[0].unavailableReason").isEqualTo(code);
        assertRejected(postAs("S001", "confirm"), HttpStatus.CONFLICT, code);
        assertRejected(postAs("S001", "decline"), HttpStatus.CONFLICT, code);
    }

    private MvcTestResult listAs(String username) {
        return mvc.get().uri("/api/student/admissions?batchId=" + batchId)
                .with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private MvcTestResult postAs(String username, String answer) {
        return mvc.post().uri("/api/student/admissions/" + admissionId + "/" + answer)
                .with(user(accounts.loadUserByUsername(username))).with(csrf()).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
