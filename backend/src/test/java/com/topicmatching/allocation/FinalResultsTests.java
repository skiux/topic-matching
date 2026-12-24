package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import com.topicmatching.person.ParticipantService;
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

    @Autowired
    private ParticipantService participantService;

    @Test
    @DisplayName("AC-72 ① 调剂轮没有关闭，或还有 MANUAL 的学生：不能发布最终公示，也不能结束批次")
    void needsEveryStudentToBeSettled() {
        assertRefused(this::publish);
        assertRefused(this::close);

        freeze();
        commit();

        assertRefused(this::publish);
        assertRefused(this::close);
        jdbcTemplate.update("UPDATE selection_batch SET status = 'DRAFT'");
        assertRefused(this::close);
    }

    @Test
    @DisplayName("AC-65 调剂轮被跳过：可以导出、发布最终公示和结束批次，调剂运行次数为 0")
    void needsNoAllocation() {
        List.of("S1", "S2", "S3", "S4")
                .forEach(student -> participantService.exclude(batchId, students.get(student), "休学", admin));
        testData.stage(roundId, "SKIPPED");

        assertThat(export()).hasStatusOk();
        assertThat(publish()).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"allocationRuns": 0, "admissions": [{"studentNo": "S5"}]}
                """);
        assertThat(close()).hasStatusOk();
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
        assertRefused(this::close);
        assertThat(publish()).hasStatusOk();
        reassign("S5", "G");
        assertRefused(this::close);
        assertThat(publish()).bodyJson().extractingPath("$.publication.versionNo").isEqualTo(2);

        assertThat(close()).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"id": %d, "status": "CLOSED", "currentStage": null}
                """.formatted(batchId));

        assertThat(testData.operationLogs()).last().isEqualTo("CLOSE_BATCH BATCH " + batchId
                + " by root-admin {\"status\": \"IN_PROGRESS\"} -> {\"status\": \"CLOSED\"}");
        String participants = "/batches/" + batchId + "/participants/";
        long run = jdbcTemplate.queryForObject("SELECT MIN(id) FROM allocation_run", Long.class);
        Object closed = testData.businessRows();
        for (MvcTestResult request : List.of(close(), publish(), post("/rounds/" + roundId + "/allocation/commit"),
                post("/rounds/" + roundId + "/allocation/freeze"), post("/allocation-runs/" + run + "/void"),
                post(participants + students.get("S1") + "/exclude"),
                post(participants + students.get("S6") + "/readmit"),
                post("/rounds/" + dualSelectionRound + "/publications"))) {
            assertThat(request).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                    .isEqualTo("STAGE_CLOSED");
        }
        assertThat(testData.businessRows()).isEqualTo(closed);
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

    @Test
    @DisplayName("AC-24、AC-45、AC-73 导出：调剂轮关闭前 STAGE_CLOSED；之后两个工作表与当时的数据一致，单元格都是文本；写入流水")
    void exportsTheResults() throws Exception {
        Object before = testData.businessRows();
        assertThat(export()).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("STAGE_CLOSED");
        assertThat(testData.businessRows()).isEqualTo(before);
        jdbcTemplate.update("UPDATE topic SET title = '=1+1' WHERE title = 'G'");
        jdbcTemplate.update("UPDATE admission SET decided_at = '2027-06-01 16:30:00'");
        freeze();
        commit();

        MvcTestResult result = export();

        assertThat(result).hasStatusOk().hasHeader("Content-Disposition",
                "attachment; filename=\"results-" + batchId + ".xlsx\"");
        try (XSSFWorkbook workbook = open(result)) {
            List<List<String>> matched = rows(workbook.getSheet("已匹配"));
            assertThat(matched.get(0)).containsExactly("学号", "姓名", "专业", "班级", "题目", "教师工号", "指导教师", "来源", "确认方式",
                    "确认或生效时间");
            assertThat(matched.subList(1, matched.size())).extracting(row -> row.get(0))
                    .containsExactly("S1", "S2", "S3", "S5");
            assertThat(matched.get(1).subList(7, 9)).containsExactly("调剂", "调剂提交生效");
            assertThat(matched.get(4)).containsExactly("S5", "学生 S5", "数学", "一班", "=1+1", "T001", "教师 T001",
                    "第 1 轮双选", "学生确认", "2027-06-02 00:30:00");
            assertThat(rows(workbook.getSheet("未解决"))).containsExactly(List.of("学号", "姓名", "专业", "班级", "状态"),
                    List.of("S4", "学生 S4", "数学", "一班", "待人工指派"), List.of("S6", "学生 S6", "软件", "一班", "已退出本批次"));
        }
        assertThat(testData.operationLogs()).last().isEqualTo("EXPORT_RESULTS BATCH " + batchId
                + " by root-admin -> {\"matched\": 4, \"unresolved\": 2}");
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");
        assertThat(export()).hasStatusOk();
    }

    @Test
    @DisplayName("AC-24、AC-73、AC-77 有录取被解除后导出：“已匹配”与生效的录取一致，每种来源各有其确认方式；最终公示中预分配单列")
    void showsEverySource() throws Exception {
        settle();
        // The order of S1 and S2 decides which of them has got A
        reassign("S2", jdbcTemplate.queryForObject("""
                SELECT t.title FROM admission a JOIN topic t ON t.id = a.topic_id WHERE a.student_id = ?
                """, String.class, students.get("S2")));
        jdbcTemplate.update("""
                UPDATE admission SET source = 'PRE_ASSIGNED', round_id = NULL, application_id = NULL
                WHERE source = 'DUAL_SELECTION'
                """);

        try (XSSFWorkbook workbook = open(export())) {
            List<List<String>> matched = rows(workbook.getSheet("已匹配"));
            assertThat(matched.subList(1, matched.size())).extracting(row -> row.get(0) + " " + row.get(4) + " "
                    + row.get(5)).containsExactlyElementsOf(jdbcTemplate.queryForList("""
                    SELECT CONCAT_WS(' ', s.student_no, t.title, p.teacher_no)
                    FROM admission a
                    JOIN student s ON s.id = a.student_id
                    JOIN topic t ON t.id = a.topic_id
                    JOIN teacher p ON p.id = a.teacher_id
                    WHERE a.status = 'EFFECTIVE' ORDER BY s.student_no
                    """, String.class));
            // S3 has got the topic by drawing
            assertThat(matched.subList(1, matched.size())).extracting(row -> String.join(" ", row.subList(7, 9)))
                    .containsExactly("调剂 调剂提交生效", "人工 人工指派", "调剂 调剂提交生效", "人工 人工指派",
                            "人工（预分配） 预分配");
        }
        assertThat(publish()).bodyJson().extractingPath("$.admissions[*].source").asArray()
                .containsExactly("ALLOCATION", "MANUAL", "ALLOCATION", "MANUAL", "PRE_ASSIGNED");
    }

    private static XSSFWorkbook open(MvcTestResult result) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()));
    }

    private MvcTestResult export() {
        return getAs("root-admin", "/api/admin/batches/" + batchId + "/results/export");
    }

    /** Fails if a cell is not a text. */
    private static List<List<String>> rows(Sheet sheet) {
        List<List<String>> rows = new ArrayList<>();
        for (Row row : sheet) {
            List<String> cells = new ArrayList<>();
            for (Cell cell : row) {
                assertThat(cell.getCellType()).isEqualTo(CellType.STRING);
                cells.add(cell.getStringCellValue());
            }
            rows.add(cells);
        }
        return rows;
    }

    /** The round is frozen twice, and S4 gets a second place in the only topic for mathematics. */
    private void settle() {
        allocationService.voidPlan(freeze().getId(), "名额有误", admin);
        freeze();
        commit();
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
                .contentType(MediaType.APPLICATION_JSON).content("{\"runId\": 1, \"reason\": \"原因\"}")
                .exchange();
    }

    private MvcTestResult getAs(String username, String uri) {
        return mvc.get().uri(uri).with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private void assertRefused(Supplier<MvcTestResult> request) {
        Object before = testData.businessRows();
        assertThat(request.get()).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("INVALID_STATE_TRANSITION");
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
