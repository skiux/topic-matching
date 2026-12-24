package com.topicmatching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** The student S001 in the filling stage of the first round, with one topic for computer science. */
@SpringBootTest
@AutoConfigureMockMvc
class StudentTopicApiTests {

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

    private long computing;
    private long software;
    private long batchId;
    private long earlierRound;
    private long roundId;
    private long teacherId;
    private long studentId;
    private long topicId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        computing = testData.major("计算机");
        software = testData.major("软件");
        batchId = testData.batch();
        earlierRound = testData.dualSelectionRound(batchId, 1);
        roundId = testData.dualSelectionRound(batchId, 2);
        testData.stage(earlierRound, "CLOSED");
        testData.stage(roundId, "FILLING");
        jdbcTemplate.update("UPDATE round_stage SET end_at = '2099-01-01'");
        studentId = testData.student("S001", computing);
        testData.participant(batchId, studentId);
        testData.participant(batchId, testData.student("S002", software));
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 20);
        topicId = topic("推荐系统", 2, computing);
        // Does not keep the student from applying again
        testData.application(earlierRound, studentId, topicId, 1, "RETURNED", "PHASE_TIMEOUT");
    }

    @Test
    @DisplayName("AC-57 只列出已通过、未撤下且面向本人专业的题目，带余量、有效志愿数和上限，以及本人的志愿数和 K")
    void listsTheTopicsOfTheMajor() {
        long shared = topic("数据库", 3, computing, software);
        topic("软件测试", 1, software);
        review(topic("已撤下", 1, computing), "WITHDRAWN");
        review(topic("待审核", 1, computing), "PENDING_REVIEW");
        apply(shared);
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE id = ?", shared);

        assertThat(list("")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"round": {"id": %d, "roundNo": 2, "stage": "FILLING", "stageEndAt": "2099-01-01T00:00:00Z",
                           "preferenceLimit": 3, "activeApplications": 1, "unavailableReason": null},
                 "topics": {"total": 2, "items": [
                  {"id": %d, "title": "推荐系统", "topicType": null, "topicSource": null, "teacherName": "教师 T001",
                   "capacity": 2, "remainingPlaces": 2, "activeApplications": 0, "applicationLimit": 6,
                   "applied": false, "unavailableReason": null},
                  {"id": %d, "title": "数据库", "topicType": null, "topicSource": null, "teacherName": "教师 T001",
                   "capacity": 3, "remainingPlaces": 2, "activeApplications": 1, "applicationLimit": 6,
                   "applied": true, "unavailableReason": null}]}}
                """.formatted(roundId, topicId, shared));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            REAPPLY_NOT_ALLOWED       | UPDATE application SET reason_code = 'TEACHER'
            REAPPLY_NOT_ALLOWED       | UPDATE application SET status = 'CANCELLED', reason_code = 'STUDENT_DECLINED'
            APPLICATION_LIMIT_REACHED | UPDATE round_topic_limit SET active_count = application_limit
            TOPIC_QUOTA_EXHAUSTED     | UPDATE topic SET occupied = capacity
            MAJOR_QUOTA_EXHAUSTED     | UPDATE topic_major_quota SET occupied = effective_quota
            """)
    @DisplayName("AC-04、AC-57 不可选的题目标注原因，与提交时的错误码一致，并被“仅显示可报”排除")
    void showsWhyATopicIsUnavailable(String reason, String situation) {
        jdbcTemplate.update(situation);

        assertThatTheReasonIs(reason);
        assertThat(apply(topicId)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo(reason);
        assertThat(list("&availableOnly=true")).bodyJson().extractingPath("$.topics").asMap()
                .containsEntry("total", 0);
    }

    @Test
    @DisplayName("AC-57 “本专业配额已满”按本人的专业计算；教师名额用完时题目也已录满，不单列这一原因")
    void countsThePlacesOfTheOwnMajor() {
        long shared = topic("跨专业", 2, computing, software);
        jdbcTemplate.update("UPDATE topic_major_quota SET override_quota = 1 WHERE topic_id = ?", shared);
        String oneMajor = "UPDATE topic_major_quota SET occupied = (major_id = ?) WHERE topic_id = ?";
        jdbcTemplate.update(oneMajor, software, shared);
        assertThatTheReasonsAre(null, null);

        jdbcTemplate.update(oneMajor, computing, shared);
        assertThatTheReasonsAre(null, "MAJOR_QUOTA_EXHAUSTED");

        jdbcTemplate.update("UPDATE topic SET occupied = capacity");
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = capacity");
        assertThatTheReasonsAre("TOPIC_QUOTA_EXHAUSTED", "TOPIC_QUOTA_EXHAUSTED");
    }

    @Test
    @DisplayName("AC-71 ④ 取消排除后，本轮报过的题目标注不能再报，与提交时的错误码一致；下一轮可以报")
    void showsThatACancelledApplicationIsFinal() {
        jdbcTemplate.update("DELETE FROM application");
        testData.application(roundId, studentId, topicId, 1, "CANCELLED", "STUDENT_EXCLUDED");

        assertThatTheReasonIs("INVALID_STATE_TRANSITION");
        assertRejected(apply(topicId), HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION");

        jdbcTemplate.update("UPDATE application SET round_id = ?", earlierRound);
        assertThatTheReasonIs(null);
        assertThat(apply(topicId)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    @DisplayName("一道题目有多个不可选的原因时，取提交时先校验的一项")
    void showsTheReasonThatIsCheckedFirst() {
        jdbcTemplate.update("UPDATE topic SET occupied = capacity");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = effective_quota");
        assertThatTheReasonIs("TOPIC_QUOTA_EXHAUSTED");

        jdbcTemplate.update("UPDATE round_topic_limit SET active_count = application_limit");
        assertThatTheReasonIs("APPLICATION_LIMIT_REACHED");

        jdbcTemplate.update("UPDATE application SET reason_code = 'TEACHER'");
        assertThatTheReasonIs("REAPPLY_NOT_ALLOWED");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            STUDENT_ALREADY_ADMITTED    | UPDATE batch_student SET match_status = 'MATCHED'
            STUDENT_EXCLUDED_FROM_BATCH | UPDATE batch_student SET match_status = 'EXCLUDED'
            STAGE_CLOSED                | UPDATE selection_round SET stage = 'PROCESSING_1' WHERE stage = 'FILLING'
            STAGE_CLOSED                | UPDATE round_stage SET end_at = NOW(3)
            PREFERENCE_LIMIT_REACHED    | UPDATE selection_round SET preference_limit = 1
            """)
    @DisplayName("AC-57 已匹配、EXCLUDED、不在填报阶段或已报满 K 个志愿：可以浏览，标注不能提交的原因，与提交时的错误码一致")
    void showsWhyTheStudentCannotApply(String reason, String situation) {
        apply(topic("数据库", 1, computing));
        jdbcTemplate.update(situation);

        assertThat(list("")).bodyJson().extractingPath("$.round.unavailableReason").isEqualTo(reason);
        assertThat(list("")).bodyJson().extractingPath("$.topics").asMap().containsEntry("total", 2);
        assertThat(apply(topicId)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo(reason);
    }

    @Test
    @DisplayName("AC-57 调剂轮被跳过后，已匹配的学生仍可以浏览题目：当前轮次为最后一个双选轮")
    void showsTheTopicsAfterTheAllocationIsSkipped() {
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MATCHED'");
        testData.stage(roundId, "CLOSED");
        testData.stage(testData.allocationRound(batchId, 3), "SKIPPED");

        assertThat(list("")).bodyJson().isLenientlyEqualTo("""
                {"round": {"roundNo": 2, "stage": "CLOSED", "unavailableReason": "STAGE_CLOSED"},
                 "topics": {"total": 1}}
                """);
        assertThat(get(topicId)).hasStatusOk();
    }

    @Test
    @DisplayName("AC-64 ①⑤、AC-41 调剂轮只列出余量池中本人可以选的题目；提交其他题目被拒绝，数据不变")
    void listsOnlyThePoolInTheAllocationRound() {
        long full = topic("已满", 1, computing);
        long majorFull = topic("本专业已满", 2, computing);
        long software = topic("软件测试", 1, this.software);
        long returned = topic("被退回", 1, computing);
        long declined = topic("已拒绝", 1, computing);
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE id = ?", full);
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = effective_quota WHERE topic_id = ?", majorFull);
        testData.application(earlierRound, studentId, returned, 2, "RETURNED", "TEACHER");
        testData.application(roundId, studentId, declined, 1, "CANCELLED", "STUDENT_DECLINED");
        testData.stage(roundId, "CLOSED");
        roundId = testData.allocationRound(batchId, 3);
        jdbcTemplate.update("""
                INSERT INTO round_topic_limit (round_id, topic_id, application_limit) SELECT ?, id, 2 FROM topic
                """, roundId);
        testData.stage(roundId, "PREF_FILLING");

        for (String parameters : new String[] {"", "&availableOnly=true"}) {
            assertThat(list(parameters)).bodyJson().isLenientlyEqualTo("""
                    {"round": {"roundNo": 3, "stage": "PREF_FILLING", "unavailableReason": null},
                     "topics": {"total": 1, "items": [{"id": %d, "unavailableReason": null}]}}
                    """.formatted(topicId));
        }
        Object before = testData.businessRows();
        assertRejected(apply(full), HttpStatus.CONFLICT, "TOPIC_QUOTA_EXHAUSTED");
        assertRejected(apply(majorFull), HttpStatus.CONFLICT, "MAJOR_QUOTA_EXHAUSTED");
        assertRejected(apply(software), HttpStatus.CONFLICT, "TOPIC_NOT_ELIGIBLE");
        assertRejected(apply(returned), HttpStatus.CONFLICT, "REAPPLY_NOT_ALLOWED");
        assertRejected(apply(declined), HttpStatus.CONFLICT, "REAPPLY_NOT_ALLOWED");
        assertThat(testData.businessRows()).isEqualTo(before);
        assertThat(apply(topicId)).hasStatus(HttpStatus.CREATED);
        assertThat(jdbcTemplate.queryForList("SELECT topic_id FROM application WHERE round_id = ?", Long.class,
                roundId)).containsExactly(topicId);
        assertThat(get(full)).hasStatusOk();
    }

    @Test
    @DisplayName("服务端分页；关键字匹配题目名称或教师姓名")
    void pagesAndSearches() {
        topic("推荐算法", 1, computing);
        topic("数据库", 1, computing);

        assertThat(list("&size=2&page=2")).bodyJson().extractingPath("$.topics.items[*].title").asArray()
                .containsExactly("数据库");
        assertThat(list("&size=2&page=2")).bodyJson().extractingPath("$.topics").asMap().containsEntry("total", 3);
        assertThat(list("&keyword=推荐")).bodyJson().extractingPath("$.topics.items[*].title").asArray()
                .containsExactly("推荐系统", "推荐算法");
        assertThat(list("&keyword=T001")).bodyJson().extractingPath("$.topics").asMap().containsEntry("total", 3);
        assertThat(list("&keyword=T002")).bodyJson().extractingPath("$.topics").asMap().containsEntry("total", 0);
    }

    @Test
    @DisplayName("AC-75 ① 题目详情包含决策 0017 第 5 条的字段；报名只有人数，没有学生的信息")
    void showsATopic() {
        jdbcTemplate.update("""
                UPDATE topic SET requirements = '要求', topic_type = '设计', topic_source = '科研', content = '内容',
                                 review_comment = '同意'
                """);
        jdbcTemplate.update("UPDATE teacher SET title = '教授', research_area = '数据挖掘', contact = 'A101'");
        jdbcTemplate.update("INSERT INTO topic_eligible_major VALUES (?, ?)", topicId, software);
        apply(topicId);

        assertThat(get(topicId)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"round": {"id": %d, "roundNo": 2, "stage": "FILLING", "stageEndAt": "2099-01-01T00:00:00Z",
                           "preferenceLimit": 3, "activeApplications": 1, "unavailableReason": null},
                 "topic": {"id": %d, "title": "推荐系统", "topicType": "设计", "topicSource": "科研",
                           "teacherName": "教师 T001", "capacity": 2, "remainingPlaces": 2, "activeApplications": 1,
                           "applicationLimit": 6, "applied": true, "unavailableReason": null},
                 "requirements": "要求", "content": "内容", "reviewComment": "同意",
                 "eligibleMajors": ["计算机", "软件"], "teacherTitle": "教授", "teacherResearchArea": "数据挖掘",
                 "teacherContact": "A101"}
                """.formatted(roundId, topicId));
    }

    @Test
    @DisplayName("不面向本人专业、未通过或不存在的题目：详情返回 404 NOT_FOUND")
    void hidesOtherTopics() {
        long withdrawn = topic("已撤下", 1, computing);
        review(withdrawn, "WITHDRAWN");

        for (long hidden : new long[] {topic("软件测试", 1, software), withdrawn, 0}) {
            assertRejected(get(hidden), HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
    }

    @Test
    @DisplayName("第一轮填报开始前题目还没有发布：列表为空，详情返回 404")
    void showsNothingBeforeTheTopicsArePublished() {
        jdbcTemplate.update("UPDATE selection_round SET stage = NULL, status = 'NOT_STARTED'");

        assertThat(list("")).hasStatusOk().bodyJson()
                .isStrictlyEqualTo("{\"round\": null, \"topics\": {\"items\": [], \"total\": 0}}");
        assertRejected(get(topicId), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    @DisplayName("AC-31 不在参与名单中的学生：列表和详情都返回 403 ACCESS_DENIED；缺少批次：400")
    void onlyParticipantsSeeTheTopics() {
        testData.student("S003", computing);

        assertRejected(getAs("S003", "/api/student/topics?batchId=" + batchId), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertRejected(getAs("S003", "/api/student/topics/" + topicId), HttpStatus.FORBIDDEN, "ACCESS_DENIED");
        assertRejected(getAs("S001", "/api/student/topics"), HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
    }

    private long topic(String title, int capacity, long... majors) {
        long id = testData.topic(batchId, teacherId, capacity, majors);
        jdbcTemplate.update("UPDATE topic SET title = ? WHERE id = ?", title, id);
        return id;
    }

    private void review(long topic, String status) {
        jdbcTemplate.update("UPDATE topic SET review_status = ? WHERE id = ?", status, topic);
    }

    private void assertThatTheReasonIs(String reason) {
        assertThatTheReasonsAre(reason);
    }

    /** In the order of the topics. */
    private void assertThatTheReasonsAre(Object... reasons) {
        assertThat(list("")).bodyJson().extractingPath("$.topics.items[*].unavailableReason").asArray()
                .containsExactly(reasons);
    }

    private MvcTestResult list(String parameters) {
        return getAs("S001", "/api/student/topics?batchId=" + batchId + parameters);
    }

    private MvcTestResult get(long topic) {
        return getAs("S001", "/api/student/topics/" + topic);
    }

    private MvcTestResult getAs(String username, String uri) {
        return mvc.get().uri(uri).with(user(accounts.loadUserByUsername(username))).exchange();
    }

    private MvcTestResult apply(long topic) {
        return mvc.post().uri("/api/student/applications").with(user(accounts.loadUserByUsername("S001")))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roundId\": %d, \"topicId\": %d}".formatted(roundId, topic)).exchange();
    }

    private static void assertRejected(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
