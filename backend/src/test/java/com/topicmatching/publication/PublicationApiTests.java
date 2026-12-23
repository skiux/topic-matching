package com.topicmatching.publication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.io.UnsupportedEncodingException;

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

import com.jayway.jsonpath.JsonPath;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** A round that is settled: S001 has confirmed, S002 has not answered in time; both chose the topic of T001. */
@SpringBootTest
@AutoConfigureMockMvc
class PublicationApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long batchId;
    private long roundId;
    private long teacherId;
    private long topicId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        testData.admin("root-admin");
        testData.admin("other-admin");
        majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        topicId = testData.topic(batchId, teacherId, 5, majorId);
        admission("S001", roundId, "CONFIRMED", "EFFECTIVE");
        admission("S002", roundId, "CANCELLED", "CANCELLED");
        testData.stage(roundId, "CLOSED");
    }

    @Test
    @DisplayName("AC-63 ② 结算后发布：只含本轮已生效的双选结果，字段为学号、姓名、专业、班级、题目、教师和来源；写入流水")
    void publishesTheConfirmedAdmissions() throws Exception {
        long otherRound = testData.dualSelectionRound(batchId, 2);
        admission("S003", otherRound, "CONFIRMED", "EFFECTIVE");
        long manual = admission("S004", roundId, "CONFIRMED", "EFFECTIVE");
        jdbcTemplate.update("""
                UPDATE admission SET source = 'MANUAL', application_id = NULL, round_id = NULL WHERE id = ?
                """, manual);

        MvcTestResult result = publishAs("root-admin");

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"publication": {"roundNo": 1, "versionNo": 1},
                 "admissions": [{"studentNo": "S001", "studentName": "学生 S001", "majorName": "计算机",
                                 "className": "一班", "topicTitle": "题目", "teacherName": "教师 T001",
                                 "source": "DUAL_SELECTION", "roundNo": 1}]}
                """);
        assertThat(result).bodyJson().extractingPath("$.admissions[0]").asMap().hasSize(8);
        assertThat(testData.operationLogs()).containsExactly("PUBLISH_RESULTS PUBLICATION " + idOf(result)
                + " by root-admin -> {\"versionNo\": 1, \"admissions\": 1}");
    }

    @Test
    @DisplayName("AC-63 ① 确认阶段中、未开始的轮次：409 STAGE_CLOSED；调剂轮：409 INVALID_STATE_TRANSITION；没有新增公示")
    void needsASettledRound() {
        testData.stage(roundId, "CONFIRMING");
        assertRejected(publishAs("root-admin"), HttpStatus.CONFLICT, "STAGE_CLOSED");
        roundId = testData.dualSelectionRound(batchId, 2);
        assertRejected(publishAs("root-admin"), HttpStatus.CONFLICT, "STAGE_CLOSED");
        roundId = testData.allocationRound(batchId, 3);
        assertRejected(publishAs("root-admin"), HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION");
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");
        assertRejected(publishAs("root-admin"), HttpStatus.CONFLICT, "STAGE_CLOSED");
        roundId = 0;
        assertRejected(publishAs("root-admin"), HttpStatus.NOT_FOUND, "NOT_FOUND");

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM publication", Long.class)).isZero();
    }

    @Test
    @DisplayName("决策 0015 第 4 条 解除录取后再次发布产生新版本，旧版本的内容不变")
    void publishesAChangeAsANewVersion() throws Exception {
        long first = idOf(publishAs("root-admin"));
        jdbcTemplate.update("UPDATE admission SET status = 'REVOKED'");
        jdbcTemplate.update("UPDATE student SET name = '改名'");

        long second = idOf(publishAs("other-admin"));

        assertThat(getAs("S001", "/api/publications/" + first)).hasStatusOk().bodyJson()
                .extractingPath("$.admissions[*].studentName").asArray().containsExactly("学生 S001");
        assertThat(getAs("S001", "/api/publications/" + second)).hasStatusOk().bodyJson().isLenientlyEqualTo(
                "{\"publication\": {\"roundNo\": 1, \"versionNo\": 2}, \"admissions\": []}");
        assertThat(getAs("S001", "/api/publications?batchId=" + batchId)).hasStatusOk().bodyJson()
                .extractingPath("$[*].versionNo").asArray().containsExactly(2, 1);
    }

    @Test
    @DisplayName("结果没有变化时再次发布：同一管理员得到现有的公示，他人 409 INVALID_STATE_TRANSITION，都不产生新版本")
    void doesNotPublishTheSameTwice() throws Exception {
        long first = idOf(publishAs("root-admin"));
        Object logs = testData.operationLogs();

        assertThat(idOf(publishAs("root-admin"))).isEqualTo(first);
        assertRejected(publishAs("other-admin"), HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM publication", Long.class)).isEqualTo(1);
        assertThat(testData.operationLogs()).isEqualTo(logs);
    }

    @Test
    @DisplayName("决策 0019 第 5 条 只有本批次的学生、教师和管理员可以查询，其他人 403；批次结束后仍可以查询，但不能发布")
    void onlyMembersOfTheBatchCanRead() throws Exception {
        long id = idOf(publishAs("root-admin"));
        testData.student("S900", majorId);
        testData.teacher("T900");
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");

        for (String uri : new String[] {"/api/publications/" + id, "/api/publications?batchId=" + batchId}) {
            for (String member : new String[] {"root-admin", "T001", "S002"}) {
                assertThat(getAs(member, uri)).hasStatusOk();
            }
            for (String outsider : new String[] {"S900", "T900"}) {
                assertRejected(getAs(outsider, uri), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
            }
        }
        assertRejected(getAs("root-admin", "/api/publications/0"), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertRejected(getAs("root-admin", "/api/publications?batchId=0"), HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertRejected(publishAs("root-admin"), HttpStatus.CONFLICT, "STAGE_CLOSED");
        assertRejected(publishAs("T001"), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
    }

    /** A new student with an admission to the topic; returns the id of the admission. */
    private long admission(String studentNo, long round, String application, String admission) {
        long studentId = testData.student(studentNo, majorId);
        testData.participant(batchId, studentId);
        return testData.admission(testData.application(round, studentId, topicId, 1, application, null), admission);
    }

    /** The id of the publication in the response. */
    private static long idOf(MvcTestResult result) throws UnsupportedEncodingException {
        assertThat(result).hasStatusOk();
        return JsonPath.<Integer>read(result.getResponse().getContentAsString(), "$.publication.id");
    }

    private MvcTestResult publishAs(String username) {
        return mvc.post().uri("/api/admin/rounds/" + roundId + "/publications")
                .with(user(accounts.loadUserByUsername(username))).with(csrf()).exchange();
    }

    private MvcTestResult getAs(String username, String uri) {
        return mvc.get().uri(uri).with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
