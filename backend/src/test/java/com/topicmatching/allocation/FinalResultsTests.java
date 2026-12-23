package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.quota.QuotaService;

/** After the allocation: the last student gets a topic by hand, the results are published and the batch is closed. */
@AutoConfigureMockMvc
class FinalResultsTests extends AllocationScenario {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private AdmissionService admissionService;

    @Autowired
    private QuotaService quotaService;

    @Test
    @DisplayName("AC-72 ① 调剂轮没有关闭，或还有 MANUAL 的学生：不能发布最终公示，也不能结束批次")
    void needsEveryStudentToBeSettled() {
        assertRefused(publish());
        assertRefused(close());

        freeze();
        allocationService.commit(roundId, admin);

        assertRefused(publish());
        assertRefused(close());
    }

    @Test
    @DisplayName("AC-24、AC-68、AC-72 ② 最终公示：全部生效的录取及来源，不区分志愿命中和随机分配；列出调剂运行次数；旧版本不变")
    void publishesTheResultsOfTheBatch() {
        settle();

        MvcTestResult first = publish();
        assertThat(first).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"publication": {"roundNo": null, "versionNo": 1}, "allocationRuns": 2, "admissions": [
                  {"studentNo": "S1", "source": "ALLOCATION", "roundNo": null},
                  {"studentNo": "S2", "source": "ALLOCATION", "roundNo": null},
                  {"studentNo": "S3", "source": "ALLOCATION", "roundNo": null},
                  {"studentNo": "S4", "studentName": "学生 S4", "majorName": "数学", "className": "一班",
                   "topicTitle": "G", "teacherName": "教师 T001", "source": "MANUAL", "roundNo": null},
                  {"studentNo": "S5", "topicTitle": "G", "source": "DUAL_SELECTION", "roundNo": 1}]}
                """);
        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', j.student_no, j.topic, j.teacher)
                FROM publication, JSON_TABLE(content_snapshot, '$.admissions[*]' COLUMNS (
                    student_no VARCHAR(50) PATH '$.studentNo', topic VARCHAR(200) PATH '$.topicTitle',
                    teacher VARCHAR(50) PATH '$.teacherName')) j
                """, String.class)).containsExactlyInAnyOrderElementsOf(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', s.student_no, t.title, p.name)
                FROM admission a
                JOIN student s ON s.id = a.student_id
                JOIN topic t ON t.id = a.topic_id
                JOIN teacher p ON p.id = a.teacher_id
                WHERE a.status = 'EFFECTIVE'
                """, String.class));
        // The same administrator again
        assertThat(publish()).bodyJson().extractingPath("$.publication.versionNo").isEqualTo(1);

        reassign("S3", "F");
        assertThat(publish()).bodyJson().extractingPath("$.publication.versionNo").isEqualTo(2);
        assertThat(topicOfS3(1)).isNotEqualTo("F");
        assertThat(topicOfS3(2)).isEqualTo("F");
    }

    @Test
    @DisplayName("AC-72 ③④ 最终公示之后又有录取变更，即使改回原样，也须重新发布才能结束；结束后写请求都返回 STAGE_CLOSED，仍可以查询")
    void closesTheBatchAfterTheLastPublication() {
        settle();
        assertRefused(close());
        assertThat(publish()).hasStatusOk();
        reassign("S5", "G");
        assertRefused(close());
        assertThat(publish()).bodyJson().extractingPath("$.publication.versionNo").isEqualTo(2);

        assertThat(close()).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"id": %d, "status": "CLOSED", "currentStage": null}
                """.formatted(batchId));

        assertThat(testData.operationLogs()).last().isEqualTo("CLOSE_BATCH BATCH " + batchId
                + " by root-admin {\"status\": \"IN_PROGRESS\"} -> {\"status\": \"CLOSED\"}");
        for (MvcTestResult request : List.of(close(), publish(), post("/rounds/" + roundId + "/allocation/commit"),
                post("/rounds/" + roundId + "/allocation/freeze"),
                post("/rounds/" + dualSelectionRound + "/publications"))) {
            assertThat(request).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                    .isEqualTo("STAGE_CLOSED");
        }
        assertThat(getAs("S1", "/api/publications?batchId=" + batchId)).bodyJson()
                .extractingPath("$[*].versionNo").asArray().containsExactly(2, 1);
        reconciliation.verify();
    }

    @Test
    @DisplayName("BAT-2 核对不一致：RECONCILIATION_FAILED，批次仍为进行中")
    void refusesToCloseInconsistentData() {
        settle();
        publish();
        jdbcTemplate.update("UPDATE topic SET occupied = 0 WHERE title = 'A'");

        assertThat(close()).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("RECONCILIATION_FAILED");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM selection_batch", String.class))
                .isEqualTo("IN_PROGRESS");
    }

    /** The round is frozen twice, and S4 gets a second place in the only topic for mathematics. */
    private void settle() {
        allocationService.voidPlan(freeze().getId(), "名额有误", admin);
        freeze();
        allocationService.commit(roundId, admin);
        quotaService.updateTopicCapacity(topics.get("G"), 2, admin);
        admissionService.assign(admin, batchId, students.get("S4"), topics.get("G"), "数学专业", false);
    }

    /** Takes the student's admission back and makes another one. */
    private void reassign(String student, String topic) {
        long admission = jdbcTemplate.queryForObject(
                "SELECT id FROM admission WHERE student_id = ? AND active_flag = 1", Long.class, students.get(student));
        admissionService.revoke(admin, admission, "更换题目");
        admissionService.assign(admin, batchId, students.get(student), topics.get(topic), "更换题目", true);
    }

    private String topicOfS3(int version) {
        return jdbcTemplate.queryForObject("""
                SELECT j.topic
                FROM publication, JSON_TABLE(content_snapshot, '$.admissions[*]' COLUMNS (
                    student_no VARCHAR(50) PATH '$.studentNo', topic VARCHAR(200) PATH '$.topicTitle')) j
                WHERE version_no = ? AND j.student_no = 'S3'
                """, String.class, version);
    }

    private MvcTestResult publish() {
        return post("/batches/" + batchId + "/publications");
    }

    private MvcTestResult close() {
        return post("/batches/" + batchId + "/close");
    }

    private MvcTestResult post(String path) {
        return mvc.post().uri("/api/admin" + path).with(user(accounts.loadUserByUsername("root-admin"))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}").exchange();
    }

    private MvcTestResult getAs(String username, String uri) {
        return mvc.get().uri(uri).with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private static void assertRefused(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("INVALID_STATE_TRANSITION");
    }
}
