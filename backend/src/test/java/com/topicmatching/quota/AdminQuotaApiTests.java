package com.topicmatching.quota;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** A batch with 3 participants in computing and 1 in software; the teacher T001 has a quota of 5. */
@SpringBootTest
@AutoConfigureMockMvc
class AdminQuotaApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private AdmissionService admissionService;

    @Autowired
    private QuotaOverviewService quotaOverviewService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long computing;
    private long software;
    private List<Long> computingStudents;
    private long batchId;
    private long roundId;
    private long teacherId;
    private String teacherQuotas;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        testData.admin("root-admin");
        computing = testData.major("计算机");
        software = testData.major("软件");
        batchId = testData.batch();
        computingStudents = testData.participants(batchId, computing, 3);
        testData.participants(batchId, software, 1);
        roundId = testData.dualSelectionRound(batchId, 1);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        teacherQuotas = "/api/admin/batches/" + batchId + "/teacher-quotas";
    }

    @Test
    @DisplayName("批量设置教师名额：包括首次设置，返回这些教师的现状，每项一条流水；重复提交不写入")
    void setsTeacherQuotas() {
        long newTeacher = testData.teacher("T002");
        testData.topic(batchId, teacherId, 2, computing);
        String request = """
                {"quotas": [{"teacherId": %d, "capacity": 3}, {"teacherId": %d, "capacity": 4}]}
                """.formatted(newTeacher, teacherId);

        assertThat(put(teacherQuotas, request)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{"teacherId": %d, "teacherNo": "T001", "name": "教师 T001", "capacity": 4, "occupied": 0,
                  "topicCapacity": 2},
                 {"teacherId": %d, "teacherNo": "T002", "name": "教师 T002", "capacity": 3, "occupied": 0,
                  "topicCapacity": 0}]
                """.formatted(teacherId, newTeacher));
        assertThat(testData.operationLogs()).containsExactly(
                "UPDATE_TEACHER_QUOTA TEACHER_QUOTA " + newTeacher + " by root-admin -> {\"capacity\": 3}",
                "UPDATE_TEACHER_QUOTA TEACHER_QUOTA " + teacherId
                        + " by root-admin {\"capacity\": 5} -> {\"capacity\": 4}");

        Object before = testData.businessRows();
        assertThat(put(teacherQuotas, request)).hasStatusOk();
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-02 ②、AC-33 ① 有一项不满足时整份拒绝，errors 指出是哪一项，其他教师的名额也不变")
    void rejectsTheWholeListOfTeacherQuotas() {
        long newTeacher = testData.teacher("T002");
        testData.topic(batchId, teacherId, 3, computing);
        String request = """
                {"quotas": [{"teacherId": %d, "capacity": 3}, {"teacherId": %d, "capacity": %d}]}
                """;

        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED, "quotas[1].capacity",
                teacherQuotas, request.formatted(newTeacher, teacherId, 2));
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 2");
        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED, "quotas[1].capacity",
                teacherQuotas, request.formatted(newTeacher, teacherId, 1));
        testData.stage(roundId, "FILLING");
        assertRejected(ErrorCode.STAGE_CLOSED, "quotas[1].capacity",
                teacherQuotas, request.formatted(newTeacher, teacherId, 4));

        assertRejected(ErrorCode.NOT_FOUND, "quotas[1].teacherId", teacherQuotas, request.formatted(newTeacher, 0, 1));
        assertRejected(ErrorCode.VALIDATION_FAILED, "quotas[1].teacherId",
                teacherQuotas, request.formatted(newTeacher, newTeacher, 1));
        assertRejected(ErrorCode.VALIDATION_FAILED, "quotas[1].capacity",
                teacherQuotas, request.formatted(newTeacher, teacherId, -1));
        assertRejected(ErrorCode.VALIDATION_FAILED, "quotas", teacherQuotas, "{\"quotas\": []}");
        assertThat(put(teacherQuotas, request.formatted(newTeacher, teacherId, null)))
                .bodyJson().extractingPath("$.errors[0].reason").isEqualTo("不能为空");
    }

    @Test
    @DisplayName("查询教师名额：列出全部教师，没有名额的为空；分页，可按部分工号或姓名筛选")
    void listsTheTeachers() {
        testData.teacher("T003");
        long second = testData.teacher("T002");
        jdbcTemplate.update("UPDATE teacher SET name = '王老师' WHERE id = ?", second);
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 1");
        testData.topic(batchId, teacherId, 2, computing);
        testData.topic(batchId, teacherId, 1, computing);
        jdbcTemplate.update("UPDATE topic SET review_status = 'DRAFT' WHERE capacity = 1");
        testData.teacherQuota(testData.batch(), second, 9);

        assertThat(get(teacherQuotas + "?size=2")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"total": 3, "items": [
                  {"teacherId": %d, "teacherNo": "T001", "name": "教师 T001", "capacity": 5, "occupied": 1,
                   "topicCapacity": 2},
                  {"teacherId": %d, "teacherNo": "T002", "name": "王老师", "capacity": null, "occupied": 0,
                   "topicCapacity": 0}]}
                """.formatted(teacherId, second));
        assertThat(get(teacherQuotas + "?size=2&page=2")).bodyJson().extractingPath("$.items[*].teacherNo")
                .asArray().containsExactly("T003");
        for (String keyword : List.of("t002", "王")) {
            MvcTestResult found = get(teacherQuotas + "?keyword=" + keyword);
            assertThat(found).bodyJson().extractingPath("$.items[*].teacherNo").asArray().containsExactly("T002");
            assertThat(found).bodyJson().extractingPath("$.total").isEqualTo(1);
        }
    }

    @Test
    @DisplayName("调整容量：返回题目的容量、占用、各专业配额和各轮选报上限；容量至少为 1，不能大到溢出")
    void changesTheCapacityOfATopic() {
        long allocation = testData.allocationRound(batchId, 2);
        long topicId = testData.topic(batchId, teacherId, 2, computing, software);
        String topic = "/api/admin/topics/" + topicId;

        assertThat(put(topic + "/capacity", "{\"capacity\": 4}")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"topicId": %d, "capacity": 4, "occupied": 0,
                 "majors": [
                   {"majorId": %d, "majorName": "计算机", "calculatedQuota": 3, "overrideQuota": null,
                    "overrideReason": null, "effectiveQuota": 3, "occupied": 0},
                   {"majorId": %d, "majorName": "软件", "calculatedQuota": 1, "overrideQuota": null,
                    "overrideReason": null, "effectiveQuota": 1, "occupied": 0}],
                 "rounds": [
                   {"roundId": %d, "roundNo": 1, "type": "DUAL_SELECTION", "applicationLimit": 6, "activeCount": 0},
                   {"roundId": %d, "roundNo": 2, "type": "ALLOCATION", "applicationLimit": null, "activeCount": 0}]}
                """.formatted(topicId, computing, software, roundId, allocation));

        assertRejected(ErrorCode.VALIDATION_FAILED, "capacity", topic + "/capacity", "{\"capacity\": 0}");
        testData.topic(batchId, teacherId, 1, computing);
        MvcTestResult tooLarge = put(topic + "/capacity", "{\"capacity\": 2147483647}");
        assertThat(tooLarge).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("QUOTA_SUM_EXCEEDED");
    }

    @Test
    @DisplayName("AC-27 覆盖专业配额：有效配额为覆盖值并记入流水，容量变化时不重算，占满后不能再录取该专业的学生")
    void overridesMajorQuotas() {
        long topicId = testData.topic(batchId, teacherId, 3, computing, software);
        String path = "/api/admin/topics/" + topicId + "/major-quotas";

        MvcTestResult result = put(path, """
                {"reason": "控制比例", "overrides": [{"majorId": %d, "overrideQuota": 1},
                                                    {"majorId": %d, "overrideQuota": 3}]}
                """.formatted(computing, software));
        assertThat(result).hasStatusOk().bodyJson().extractingPath("$.majors[*].effectiveQuota").asArray()
                .containsExactly(1, 3);
        assertThat(result).bodyJson().extractingPath("$.majors[0].overrideReason").isEqualTo("控制比例");
        assertThat(testData.operationLogs()).containsExactly(
                "OVERRIDE_MAJOR_QUOTA MAJOR_QUOTA " + computing + " by root-admin"
                        + " {\"calculated\": 3} -> {\"override\": 1, \"calculated\": 3} 控制比例",
                "OVERRIDE_MAJOR_QUOTA MAJOR_QUOTA " + software + " by root-admin"
                        + " {\"calculated\": 1} -> {\"override\": 3, \"calculated\": 1} 控制比例");
        assertThat(put("/api/admin/topics/" + topicId + "/capacity", "{\"capacity\": 4}")).hasStatusOk()
                .bodyJson().extractingPath("$.majors[*].effectiveQuota").asArray().containsExactly(1, 3);

        testData.stage(roundId, "PROCESSING_1");
        long first = testData.application(roundId, computingStudents.get(0), topicId, 1, "SUBMITTED", null);
        long second = testData.application(roundId, computingStudents.get(1), topicId, 1, "SUBMITTED", null);
        long teacher = testData.teacherUser(teacherId);
        admissionService.admit(teacher, first);
        assertThatThrownBy(() -> admissionService.admit(teacher, second)).isInstanceOfSatisfying(
                BusinessException.class, ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.MAJOR_QUOTA_EXHAUSTED));

        testData.stage(roundId, "CLOSED");
        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED, "overrides[1].overrideQuota", path, """
                {"reason": "原因", "overrides": [{"majorId": %d, "overrideQuota": 2},
                                                {"majorId": %d, "overrideQuota": 0}]}
                """.formatted(software, computing));
        // null returns to the calculated quota
        assertThat(put(path, """
                {"reason": "原因", "overrides": [{"majorId": %d, "overrideQuota": null}]}
                """.formatted(computing))).hasStatusOk()
                .bodyJson().extractingPath("$.majors[*].effectiveQuota").asArray().containsExactly(3, 3);
    }

    @Test
    @DisplayName("AC-27 不填原因、覆盖值高于容量、专业重复：400 VALIDATION_FAILED；题目不面向该专业：404；数据不变")
    void validatesOverrides() {
        long topicId = testData.topic(batchId, teacherId, 3, computing);
        String path = "/api/admin/topics/" + topicId + "/major-quotas";
        String request = """
                {"reason": "%s", "overrides": [{"majorId": %d, "overrideQuota": 1},
                                              {"majorId": %d, "overrideQuota": 1}]}
                """;

        assertRejected(ErrorCode.VALIDATION_FAILED, "reason", path, """
                {"reason": " ", "overrides": [{"majorId": %d, "overrideQuota": 1}]}
                """.formatted(computing));
        assertRejected(ErrorCode.VALIDATION_FAILED, "overrides[0].overrideQuota", path, """
                {"reason": "原因", "overrides": [{"majorId": %d, "overrideQuota": 4}]}
                """.formatted(computing));
        assertRejected(ErrorCode.VALIDATION_FAILED, "overrides[1].majorId", path,
                request.formatted("原因", computing, computing));
        assertRejected(ErrorCode.NOT_FOUND, "overrides[1].majorId", path,
                request.formatted("原因", computing, software));
    }

    @Test
    @DisplayName("AC-33 ② 设置选报上限：返回现值；第一轮超过 6、小于 1 或轮次已开始时整份拒绝，指出是哪一项")
    void setsApplicationLimits() {
        long first = testData.topic(batchId, teacherId, 1, computing);
        long second = testData.topic(batchId, teacherId, 1, computing);
        String path = "/api/admin/rounds/" + roundId + "/topic-limits";
        String request = """
                {"limits": [{"topicId": %d, "applicationLimit": 2}, {"topicId": %d, "applicationLimit": %d}]}
                """;

        assertThat(put(path, request.formatted(second, first, 5))).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{"topicId": %d, "applicationLimit": 5, "activeCount": 0},
                 {"topicId": %d, "applicationLimit": 2, "activeCount": 0}]
                """.formatted(first, second));

        assertRejected(ErrorCode.VALIDATION_FAILED, "limits[1].applicationLimit", path,
                request.formatted(first, second, 7));
        assertRejected(ErrorCode.VALIDATION_FAILED, "limits[1].applicationLimit", path,
                request.formatted(first, second, 0));
        assertRejected(ErrorCode.NOT_FOUND, "limits[1].topicId", path, request.formatted(first, 0, 1));
        assertRejected(ErrorCode.VALIDATION_FAILED, "limits[1].topicId", path, request.formatted(first, first, 1));
        jdbcTemplate.update("UPDATE topic SET review_status = 'WITHDRAWN' WHERE id = ?", second);
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, "limits[1].topicId", path,
                request.formatted(first, second, 3));

        testData.stage(roundId, "FILLING");
        assertThat(put(path, request.formatted(first, second, 3))).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("STAGE_CLOSED");
    }

    @Test
    @DisplayName("BR-08 供需：总量为已通过题目的余量，专业为各题目中两层余量的较小值之和，对照没有匹配也没有退出的人数")
    void comparesTheSupplyWithTheUnmatchedParticipants() {
        long network = testData.major("网络");
        testData.major("没有参与学生的专业");
        testData.participants(batchId, network, 1);
        long full = testData.topic(batchId, teacherId, 2, computing);
        jdbcTemplate.update("UPDATE topic SET occupied = 1");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = 1");
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 1");
        // One place left in the topic, but none for the major
        jdbcTemplate.update("UPDATE topic_major_quota SET override_quota = 1 WHERE topic_id = ?", full);
        // The quota of computing is 2 and that of software 1; together they exceed the capacity
        testData.topic(batchId, teacherId, 2, computing, software);
        long pending = testData.topic(batchId, teacherId, 1, network);
        jdbcTemplate.update("UPDATE topic SET review_status = 'PENDING_REVIEW' WHERE id = ?", pending);
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MATCHED' WHERE student_id = ?",
                computingStudents.get(0));
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'EXCLUDED' WHERE major_id = ?", network);
        // Wait for the commit of the allocation, or after it for an assignment by hand
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MANUAL' WHERE major_id = ?", software);
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'ALLOCATING' WHERE student_id = ?",
                computingStudents.get(1));

        assertThat(get("/api/admin/batches/" + batchId + "/quota-statistics")).hasStatusOk().bodyJson()
                .isStrictlyEqualTo("""
                        {"teacherCapacity": 5, "teacherOccupied": 1, "topicCapacity": 4, "topicOccupied": 1,
                         "freePlaces": 3, "unmatched": 3,
                         "majors": [
                           {"majorId": %d, "majorName": "计算机", "quota": 3, "occupied": 1, "freePlaces": 2,
                            "unmatched": 2},
                           {"majorId": %d, "majorName": "软件", "quota": 1, "occupied": 0, "freePlaces": 1,
                            "unmatched": 1},
                           {"majorId": %d, "majorName": "网络", "quota": 0, "occupied": 0, "freePlaces": 0,
                            "unmatched": 0}]}
                        """.formatted(computing, software, network));
        assertThat(quotaOverviewService.getSupply(batchId)).isEqualTo(new Supply(3, 3, List.of(
                new MajorSupply(computing, "计算机", 3, 1, 2, 2),
                new MajorSupply(software, "软件", 1, 0, 1, 1),
                new MajorSupply(network, "网络", 0, 0, 0, 0))));
    }

    @Test
    @DisplayName("批次、题目或轮次不存在：404 NOT_FOUND；空的批次可以查询统计")
    void unknownResources() {
        for (String path : List.of("batches/0/teacher-quotas", "batches/0/quota-statistics", "topics/0/quotas")) {
            assertThat(get("/api/admin/" + path)).hasStatus(HttpStatus.NOT_FOUND);
        }
        assertThat(put("/api/admin/batches/0/teacher-quotas",
                "{\"quotas\": [{\"teacherId\": %d, \"capacity\": 1}]}".formatted(teacherId)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(put("/api/admin/topics/0/capacity", "{\"capacity\": 1}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(put("/api/admin/rounds/0/topic-limits",
                "{\"limits\": [{\"topicId\": 1, \"applicationLimit\": 1}]}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get("/api/admin/batches/" + testData.batch() + "/quota-statistics")).hasStatusOk();
    }

    @Test
    @DisplayName("AC-22 教师不能调整名额：403 ACCESS_DENIED")
    void onlyAdministratorsChangeQuotas() {
        assertThat(sendAs("T001", HttpMethod.PUT, teacherQuotas,
                "{\"quotas\": [{\"teacherId\": %d, \"capacity\": 9}]}".formatted(teacherId)))
                .hasStatus(HttpStatus.FORBIDDEN).bodyJson().extractingPath("$.code").isEqualTo("ACCESS_DENIED");
    }

    private MvcTestResult get(String path) {
        return sendAs("root-admin", HttpMethod.GET, path, "");
    }

    private MvcTestResult put(String path, String body) {
        return sendAs("root-admin", HttpMethod.PUT, path, body);
    }

    private MvcTestResult sendAs(String username, HttpMethod method, String path, String body) {
        return mvc.method(method).uri(path).with(user(accounts.loadUserByUsername(username))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    /** Also checks that errors names exactly this field and that the request has changed nothing. */
    private void assertRejected(ErrorCode code, String field, String path, String body) {
        Object before = testData.businessRows();
        MvcTestResult result = put(path, body);
        assertThat(result).hasStatus(code.status()).bodyJson().extractingPath("$.code").isEqualTo(code.name());
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactly(field);
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
