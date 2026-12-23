package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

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

import com.topicmatching.application.ApplicationService;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** Three participants and the topics 数据库 and 编译器 of T001 in the filling stage of the first round. */
@SpringBootTest
@AutoConfigureMockMvc
class RoundStatisticsApiTests {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private UserDetailsService accounts;

    @Autowired
    private ApplicationService applicationService;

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
    private long databases;
    private long compilers;
    private long first;
    private long second;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        testData.admin("root-admin");
        majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        first = participant("S001");
        second = participant("S002");
        participant("S003");
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 9);
        databases = topic("数据库");
        compilers = topic("编译器");
        testData.stage(roundId, "FILLING");
    }

    @Test
    @DisplayName("AC-78 ④ 各题按志愿顺位的有效志愿数与明细一致：撤回的不计入，填报期内按学生的先后顺序计")
    void countsTheChoicesOfEveryTopic() {
        long withdrawn = apply(first, databases);
        apply(first, compilers);
        apply(second, databases);
        apply(second, compilers);
        applicationService.withdraw(first, withdrawn);

        assertThat(statistics("")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"participants": {"UNMATCHED": 3, "MATCHED": 0, "EXCLUDED": 0},
                 "applications": {"SUBMITTED": 3, "WITHDRAWN": 1, "RETURNED": 0},
                 "admissions": {"PENDING": 0, "EFFECTIVE": 0}, "settlement": null,
                 "topics": {"total": 2, "items": [
                  {"id": %d, "title": "编译器", "teacherName": "教师 T001", "capacity": 2, "occupied": 0,
                   "applicationLimit": 6, "activeApplications": 2, "firstChoices": 1, "secondChoices": 1,
                   "thirdChoices": 0},
                  {"id": %d, "activeApplications": 1, "firstChoices": 1, "secondChoices": 0, "thirdChoices": 0}]}}
                """.formatted(compilers, databases));
    }

    @Test
    @DisplayName("填报之后按保存的志愿序号计：退回的不计入，已录取和已确认的计入")
    void countsByTheSavedRankAfterTheFilling() {
        long studentId = studentOf(first);
        testData.application(roundId, studentId, databases, 1, "RETURNED", "TEACHER");
        testData.admission(testData.application(roundId, studentId, compilers, 2, "ADMITTED", null), "PENDING");
        testData.application(roundId, studentOf(second), compilers, 3, "CONFIRMED", null);
        testData.stage(roundId, "PROCESSING_2");

        assertThat(statistics("&keyword=编译")).bodyJson().isLenientlyEqualTo("""
                {"applications": {"RETURNED": 1, "ADMITTED": 1, "CONFIRMED": 1}, "admissions": {"PENDING": 1},
                 "topics": {"total": 1, "items": [{"title": "编译器", "activeApplications": 2, "firstChoices": 0,
                                                   "secondChoices": 1, "thirdChoices": 1}]}}
                """);
    }

    @Test
    @DisplayName("服务端分页和筛选；已结算的轮次带有结算时的未匹配人数和余量；不存在的轮次 404，教师 403")
    void pagesAndShowsTheSettlement() {
        jdbcTemplate.update("""
                INSERT INTO round_settlement (round_id, unmatched_students, free_places, settled_at)
                VALUES (?, '[1, 2]', '[{"topicPlaces": 2}, {"topicPlaces": 3}]', '2027-03-01')
                """, roundId);

        assertThat(getAs("root-admin", "/api/admin/rounds/" + roundId + "/statistics?size=1&page=2")).bodyJson().isLenientlyEqualTo("""
                {"settlement": {"unmatched": 2, "freePlaces": 5, "settledAt": "2027-03-01T00:00:00Z"},
                 "topics": {"total": 2, "items": [{"title": "编译器"}]}}
                """);
        assertThat(statistics("&keyword=T001")).bodyJson().extractingPath("$.topics.total").isEqualTo(2);
        assertThat(statistics("&keyword=T002")).bodyJson().extractingPath("$.topics.total").isEqualTo(0);
        assertThat(getAs("root-admin", "/api/admin/rounds/0/statistics")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(getAs("T001", "/api/admin/rounds/" + roundId + "/statistics")).hasStatus(HttpStatus.FORBIDDEN);
    }

    /** Returns the id of the account. */
    private long participant(String studentNo) {
        long studentId = testData.student(studentNo, majorId);
        testData.participant(batchId, studentId);
        return testData.studentUser(studentId);
    }

    private long studentOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT id FROM student WHERE user_id = ?", Long.class, userId);
    }

    private long topic(String title) {
        long id = testData.topic(batchId, teacherId, 2, majorId);
        jdbcTemplate.update("UPDATE topic SET title = ? WHERE id = ?", title, id);
        return id;
    }

    private long apply(long userId, long topicId) {
        return applicationService.save(userId, roundId, topicId, null).getId();
    }

    private MvcTestResult statistics(String parameters) {
        return getAs("root-admin", "/api/admin/rounds/" + roundId + "/statistics?size=20" + parameters);
    }

    private MvcTestResult getAs(String username, String uri) {
        return mvc.get().uri(uri).with(user(accounts.loadUserByUsername(username))).exchange();
    }
}
