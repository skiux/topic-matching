package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Instant;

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

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** A started batch and a newer draft, both from the template. */
@SpringBootTest
@AutoConfigureMockMvc
class BatchApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private BatchService batchService;

    @Autowired
    private TestData testData;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long admin;
    private long started;
    private long draft;

    @BeforeEach
    void createBatches() {
        databaseCleaner.clean();
        admin = testData.admin("root-admin");
        started = createBatch("2026 届", "2025-12-19 23:30:00.500");
        draft = createBatch("2027 届", "2026-12-20 01:00:00");
        batchService.start(started, admin);
    }

    @Test
    @DisplayName("管理员看到全部批次，新的在前，带当前阶段和截止时间；时间输出为带偏移的 ISO-8601")
    void administratorsSeeAllBatches() {
        assertThat(listAs("root-admin")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [
                  {"id": %d, "name": "2027 届", "status": "DRAFT", "createdAt": "2026-12-20T01:00:00Z",
                   "currentStage": null, "stageEndAt": null},
                  {"id": %d, "name": "2026 届", "status": "IN_PROGRESS", "createdAt": "2025-12-19T23:30:00.500Z",
                   "currentStage": {"roundNo": null, "stage": "TOPIC_REVIEW"}, "stageEndAt": "2027-03-08T01:00:00Z"}
                ]
                """.formatted(draft, started));
    }

    @Test
    @DisplayName("学生只看到参与名单中有本人的批次，教师只看到有本人名额的批次，都不含草稿")
    void othersSeeTheirOwnBatches() {
        long student = testData.student("S001", testData.major("计算机"));
        long teacher = testData.teacher("T001");
        assertThat(listAs("S001")).hasStatusOk().bodyJson().isStrictlyEqualTo("[]");
        assertThat(listAs("T001")).hasStatusOk().bodyJson().isStrictlyEqualTo("[]");

        for (long batchId : new long[] {started, draft}) {
            testData.participant(batchId, student);
            testData.teacherQuota(batchId, teacher, 1);
        }
        testData.stage(batchService.get(started).schedule().rounds().get(0).getId(), "FILLING");

        for (String username : new String[] {"S001", "T001"}) {
            assertThat(listAs(username)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    [{"id": %d, "currentStage": {"roundNo": 1, "stage": "FILLING"},
                      "stageEndAt": "2027-03-11T01:00:00Z"}]
                    """.formatted(started));
        }
    }

    @Test
    @DisplayName("未登录：401")
    void requiresLogin() {
        assertThat(mvc.get().uri("/api/batches")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private long createBatch(String name, String createdAt) {
        long batchId = batchService.save(name, 1, Instant.parse("2027-03-01T01:00:00Z"), admin).batch().getId();
        jdbcTemplate.update("UPDATE selection_batch SET created_at = ? WHERE id = ?", createdAt, batchId);
        return batchId;
    }

    private MvcTestResult listAs(String username) {
        return mvc.get().uri("/api/batches").with(user(accounts.loadUserByUsername(username))).exchange();
    }
}
