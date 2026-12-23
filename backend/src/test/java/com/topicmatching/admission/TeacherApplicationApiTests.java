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
import org.springframework.http.MediaType;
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
    private DatabaseCleaner databaseCleaner;

    private long topicId;
    private long applicationId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        long majorId = testData.major("计算机");
        long batchId = testData.batch();
        long roundId = testData.dualSelectionRound(batchId, 1);
        long studentId = testData.student("S001", majorId);
        testData.participant(batchId, studentId);
        long teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        testData.teacher("T002");
        topicId = testData.topic(batchId, teacherId, 1, majorId);
        testData.stage(roundId, "FILLING");
        applicationId = applicationService.save(testData.studentUser(studentId), roundId, topicId, null).getId();
        testData.stage(roundId, "PROCESSING_1");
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

    private MvcTestResult postAs(String username, String action, String request) {
        return mvc.post().uri("/api/teacher/applications/" + applicationId + "/" + action)
                .with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
