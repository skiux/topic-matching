package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.quota.MajorOverride;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.TeacherCapacity;
import com.topicmatching.quota.TeacherQuotaService;

/** The administrator follows the history of a student, a topic or the batch (BR-14). */
@AutoConfigureMockMvc
class OperationLogApiTests extends SelectionScenario {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private TeacherQuotaService teacherQuotaService;

    @Autowired
    private QuotaService quotaService;

    @Test
    @DisplayName("AC-23 学生的时间线依次为提交、录取、确认，含操作者、时间、对象和前后状态；被拒绝的请求不出现")
    void showsTheHistoryOfAStudent() {
        long topicId = topic();
        long application = apply(topicId);
        assertRejected(ErrorCode.DUPLICATE_APPLICATION, () -> applicationService.save(student, roundId, topicId, null));
        Admission admission = admit(application);
        confirm(admission.getId());

        MvcTestResult result = get("studentNo=S001");

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"total": 3, "items": [
                  {"actor": "S001", "action": "SUBMIT_APPLICATION", "entityType": "APPLICATION", "entityId": %d,
                   "roundNo": 1, "studentNo": "S001", "studentName": "学生 S001", "topicId": %d, "topicTitle": "题目",
                   "before": null, "after": {"status": "SUBMITTED"}, "reasonCode": null, "reason": null},
                  {"actor": "T001", "action": "ADMIT", "entityType": "ADMISSION", "entityId": %d,
                   "before": {"application": "SUBMITTED", "student": "UNMATCHED"},
                   "after": {"status": "PENDING", "application": "ADMITTED", "student": "MATCHED"}},
                  {"actor": "S001", "action": "CONFIRM_ADMISSION", "after": {"status": "EFFECTIVE"}}]}
                """.formatted(application, topicId, admission.getId()));
        assertThat(result).bodyJson().extractingPath("$.items[0].createdAt").asString().endsWith("Z");
        for (String condition : List.of("studentNo=S001", "topicId=" + topicId, "batchId=" + batchId)) {
            assertThat(get(condition)).bodyJson().extractingPath("$.items[*].action").asArray()
                    .containsExactly("SUBMIT_APPLICATION", "ADMIT", "CONFIRM_ADMISSION");
        }
        assertThat(get("batchId=" + batchId + "&studentNo=S001&topicId=" + topicId + "&size=1&page=3")).bodyJson()
                .extractingPath("$.items[*].action").asArray().containsExactly("CONFIRM_ADMISSION");
        assertThat(get("studentNo=S002")).bodyJson().extractingPath("$.total").isEqualTo(0);
        assertThat(get("batchId=0")).bodyJson().extractingPath("$.total").isEqualTo(0);
    }

    @Test
    @DisplayName("AC-23 系统触发的变更没有操作者，带原因码；人工操作带填写的原因")
    void showsWhoAndWhy() {
        admissionService.revoke(admin, admit(apply(topic())).getId(), "录错了学生");
        apply(topic());
        jdbcTemplate.update("UPDATE operation_log SET actor_id = NULL ORDER BY id DESC LIMIT 1");

        assertThat(get("batchId=" + batchId)).bodyJson().isLenientlyEqualTo("""
                {"total": 4, "items": [{}, {}, {"actor": "root-admin", "action": "REVOKE_ADMISSION",
                 "reasonCode": "ADMIN_REVOKED", "reason": "录错了学生"}, {"actor": null}]}
                """);
    }

    @Test
    @DisplayName("名额和配额的变更带教师或专业的名称")
    void namesTheOwnerOfAQuota() {
        long topicId = topic();
        teacherQuotaService.updateAll(batchId, List.of(new TeacherCapacity(teacherId, 6)), admin);
        quotaService.updateOverrides(topicId, List.of(new MajorOverride(majorId, 1)), "预留", admin);

        assertThat(get("batchId=" + batchId)).bodyJson().isLenientlyEqualTo("""
                {"items": [{"entityType": "TEACHER_QUOTA", "entityName": "教师 T001", "after": {"capacity": 6}},
                           {"entityType": "MAJOR_QUOTA", "entityName": "计算机", "reason": "预留"}]}
                """);
    }

    @Test
    @DisplayName("须至少有一个条件；只有管理员可以查询")
    void refusesOtherRequests() {
        assertThat(get("")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code")
                .isEqualTo("VALIDATION_FAILED");
        for (String username : new String[] {"S001", "T001"}) {
            assertThat(getAs(username, "batchId=" + batchId)).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    private MvcTestResult get(String parameters) {
        return getAs("root-admin", parameters);
    }

    private MvcTestResult getAs(String username, String parameters) {
        return mvc.get().uri("/api/admin/operation-logs?" + parameters)
                .with(user(accounts.loadUserByUsername(username))).exchange();
    }
}
