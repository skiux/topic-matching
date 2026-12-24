package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** What the administrator does by hand after the allocation (FR-14). */
@AutoConfigureMockMvc
class AdminAdmissionApiTests extends SelectionScenario {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Test
    @DisplayName("AC-69 ①⑤ 指派：返回 201 和录取；没有填写原因 400；命中排除名单时说明原因，确认后成功")
    void assignsATopic() {
        long topicId = topic();
        testData.application(roundId, studentId, topicId, 1, "RETURNED", "TEACHER");
        leaveToTheAdministrator();

        assertThat(assign(topicId, "\"reason\": \" \"")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(assign(topicId, "\"reason\": \"协商一致\"")).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .isLenientlyEqualTo("""
                {"code": "CONFIRMATION_REQUIRED",
                 "errors": [{"reason": "教师退回过该生对这道题目的志愿，或该生拒绝过这道题目的录取"}]}
                """);
        assertThat(assign(topicId, "\"reason\": \"协商一致\", \"exclusionConfirmed\": true"))
                .hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                {"topicId": %d, "applicationId": null, "source": "MANUAL", "status": "EFFECTIVE"}
                """.formatted(topicId));
    }

    @Test
    @DisplayName("录取列表只含待确认和已生效的，可以按来源和关键字筛选；解除须填写原因，解除后不再列出")
    void listsAndRevokesAdmissions() {
        long topicId = topic();
        leaveToTheAdministrator();
        long admissionId = admissionService.assign(admin, batchId, studentId, topicId, "原因", false).getId();

        String list = "/batches/" + batchId + "/admissions";
        assertThat(get(list)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"total": 1, "items": [{"id": %d, "studentId": %d, "studentNo": "S001", "studentName": "学生 S001",
                 "className": "一班", "majorName": "计算机", "topicId": %d, "topicTitle": "题目", "teacherName": "教师 T001",
                 "source": "MANUAL", "roundNo": null, "status": "EFFECTIVE"}]}
                """.formatted(admissionId, studentId, topicId));
        assertThat(get(list + "?source=MANUAL&keyword=T001")).bodyJson().extractingPath("$.total").isEqualTo(1);
        assertThat(get(list + "?source=PRE_ASSIGNED")).bodyJson().extractingPath("$.total").isEqualTo(0);
        assertThat(get(list + "?keyword=S002")).bodyJson().extractingPath("$.total").isEqualTo(0);
        assertThat(get("/batches/0/admissions")).hasStatus(HttpStatus.NOT_FOUND);

        String revoke = "/admissions/" + admissionId + "/revoke";
        Object before = testData.businessRows();
        assertThat(post(revoke, "{}")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code")
                .isEqualTo("VALIDATION_FAILED");
        assertThat(testData.businessRows()).isEqualTo(before);
        assertThat(post(revoke, "{\"reason\": \"更换题目\"}")).hasStatusOk().bodyJson().extractingPath("$.status")
                .isEqualTo("REVOKED");
        assertThat(get(list)).bodyJson().extractingPath("$.total").isEqualTo(0);
        assertThat(matchStatus()).isEqualTo("MANUAL");
    }

    @Test
    @DisplayName("可指派的题目：只含已通过且面向该生专业的，带三层余量和是否在排除名单中；有余量的在前")
    void listsWhatCanBeAssigned() {
        long full = topic();
        long ruledOut = topic();
        testData.topic(batchId, teacherId, 1, testData.major("软件"));
        jdbcTemplate.update("UPDATE topic SET review_status = 'WITHDRAWN' WHERE id = ?", topic());
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE id = ?", full);
        jdbcTemplate.update("UPDATE topic SET title = '推荐系统' WHERE id = ?", ruledOut);
        testData.application(roundId, studentId, ruledOut, 1, "RETURNED", "TEACHER");

        String list = "/batches/" + batchId + "/participants/" + studentId + "/assignable-topics";
        assertThat(get(list)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"total": 2, "items": [
                  {"id": %d, "title": "推荐系统", "teacherName": "教师 T001", "topicPlaces": 1, "majorPlaces": 1,
                   "teacherPlaces": 5, "ruledOut": true},
                  {"id": %d, "title": "题目", "teacherName": "教师 T001", "topicPlaces": 0, "majorPlaces": 1,
                   "teacherPlaces": 5, "ruledOut": false}]}
                """.formatted(ruledOut, full));
        assertThat(get(list + "?keyword=推荐")).bodyJson().extractingPath("$.total").isEqualTo(1);
        assertThat(get("/batches/" + batchId + "/participants/0/assignable-topics")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("AC-71 标记和取消 EXCLUDED 须填写原因，返回参与记录")
    void excludesAndReadmitsAStudent() {
        String participant = "/batches/" + batchId + "/participants/" + studentId;

        assertThat(post(participant + "/exclude", "{\"reason\": \"\"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(participant + "/exclude", "{\"reason\": \"休学\"}")).hasStatusOk().bodyJson()
                .extractingPath("$.matchStatus").isEqualTo("EXCLUDED");
        assertThat(post(participant + "/readmit", "{}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(participant + "/readmit", "{\"reason\": \"复学\"}")).hasStatusOk().bodyJson()
                .extractingPath("$.matchStatus").isEqualTo("UNMATCHED");
        assertThat(post("/batches/" + batchId + "/participants/0/exclude", "{\"reason\": \"休学\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    private MvcTestResult assign(long topicId, String fields) {
        return post("/batches/" + batchId + "/manual-assignments",
                "{\"studentId\": %d, \"topicId\": %d, %s}".formatted(studentId, topicId, fields));
    }

    private MvcTestResult post(String path, String request) {
        return mvc.post().uri("/api/admin" + path).with(user(accounts.loadUserByUsername("root-admin"))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }

    private MvcTestResult get(String path) {
        return mvc.get().uri("/api/admin" + path).with(user(accounts.loadUserByUsername("root-admin"))).exchange();
    }
}
