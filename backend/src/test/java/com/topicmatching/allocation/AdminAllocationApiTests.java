package com.topicmatching.allocation;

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

@AutoConfigureMockMvc
class AdminAllocationApiTests extends AllocationScenario {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Test
    @DisplayName("冻结前的概况：填报了调剂志愿的人数、供需、已有的运行记录")
    void showsTheSituation() {
        assertThat(get("/rounds/" + roundId + "/allocation")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"studentsWithPreferences": 2, "runs": [],
                 "supply": {"freePlaces": 5, "unmatched": 4, "majors": [
                   {"majorId": %d, "majorName": "计算机", "freePlaces": 2, "unmatched": 2},
                   {"majorId": %d, "majorName": "软件", "freePlaces": 3, "unmatched": 1},
                   {"majorId": %d, "majorName": "数学", "freePlaces": 0, "unmatched": 1}]}}
                """.formatted(major("计算机"), major("软件"), major("数学")));
        assertThat(get("/rounds/0/allocation")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("AC-54 ③ 冻结：没有确认时 409 并列出不足的专业，空白的原因 400；确认后返回运行记录")
    void freezesTheRound() {
        assertThat(freeze("{}")).hasStatus(HttpStatus.CONFLICT).bodyJson().isLenientlyEqualTo("""
                {"code": "CONFIRMATION_REQUIRED", "errors": [{"reason": "数学：可录名额 0 / 未匹配人数 1"}]}
                """);
        assertThat(freeze("{\"confirmationReason\": \" \"}")).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(freeze("{\"confirmationReason\": \"人工兜底\"}")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"roundId": %d, "runNo": 1, "status": "PLANNED", "algorithmVersion": "ALLOC-RSD-1", "poolSize": 4,
                 "preferenceCount": 2, "randomCount": 1, "unassignedCount": 1, "triggeredBy": "root-admin",
                 "committedBy": null, "committedAt": null, "voidedBy": null, "voidedAt": null, "voidReason": null}
                """.formatted(roundId));
        assertThat(get("/rounds/" + roundId + "/allocation")).bodyJson().extractingPath("$.runs").asArray().hasSize(1);
    }

    @Test
    @DisplayName("方案明细按处理顺序列出依据和未命中原因，可以按结果和关键字筛选，服务端分页")
    void listsThePlan() {
        String run = "/allocation-runs/" + freeze().getId();
        // S1 and S2 are treated in either order
        String second = jdbcTemplate.queryForObject("""
                SELECT s.student_no
                FROM allocation_detail d
                JOIN student s ON s.id = d.student_id
                WHERE d.preference_rank = 2
                """, String.class);

        assertThat(get(run)).hasStatusOk().bodyJson().extractingPath("$.poolSize").isEqualTo(4);
        assertThat(get(run + "/details?keyword=" + second)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"total": 1, "items": [{"studentId": %d, "studentNo": "%s", "studentName": "学生 %s", "majorName": "计算机",
                 "matchType": "ALLOCATION_PREFERENCE", "topicTitle": "B", "teacherName": "教师 T001", "preferenceRank": 2,
                 "candidateCount": null, "drawnIndex": null,
                 "preferenceMisses": [{"preferenceRank": 1, "reason": "TOPIC_FULL"}]}]}
                """.formatted(students.get(second), second, second));
        assertThat(get(run + "/details?matchType=UNASSIGNED")).bodyJson().isLenientlyEqualTo("""
                {"total": 1, "items": [{"studentNo": "S4", "topicTitle": null, "teacherName": null, "candidateCount": 0,
                 "preferenceMisses": []}]}
                """);
        assertThat(get(run + "/details?size=3&page=2")).bodyJson().isLenientlyEqualTo("""
                {"total": 4, "items": [{"sequenceNo": 4}]}
                """);
        assertThat(get("/allocation-runs/0")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get("/allocation-runs/0/details")).hasStatus(HttpStatus.NOT_FOUND);
    }

    private MvcTestResult freeze(String request) {
        return mvc.post().uri("/api/admin/rounds/" + roundId + "/allocation/freeze")
                .with(user(accounts.loadUserByUsername("root-admin"))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(request).exchange();
    }

    private MvcTestResult get(String path) {
        return mvc.get().uri("/api/admin" + path).with(user(accounts.loadUserByUsername("root-admin"))).exchange();
    }

    private long major(String name) {
        return jdbcTemplate.queryForObject("SELECT id FROM major WHERE name = ?", Long.class, name);
    }
}
