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
    private DatabaseCleaner databaseCleaner;

    private long roundId;
    private long topicId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        long majorId = testData.major("计算机");
        long batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        testData.stage(roundId, "FILLING");
        testData.participant(batchId, testData.student("S001", majorId));
        long teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 1);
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

    private MvcTestResult submitAs(String username, String request) {
        return mvc.post().uri("/api/student/applications").with(user(accounts.loadUserByUsername(username)))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
