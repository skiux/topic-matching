package com.topicmatching.topic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;

/** A batch in its topic review with participants of two majors and a teacher with a quota of 3. */
@SpringBootTest
abstract class TopicScenario {

    @Autowired
    protected TopicService topicService;

    @Autowired
    protected TestData testData;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected ReconciliationInvariant reconciliation;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    protected long computing;
    protected long software;
    protected long batchId;
    protected long roundId;
    protected long teacherId;
    protected long teacher;
    protected long admin;

    @BeforeEach
    void createScenario() {
        databaseCleaner.clean();
        computing = testData.major("计算机");
        software = testData.major("软件");
        batchId = testData.batch();
        testData.topicReview(batchId);
        roundId = testData.dualSelectionRound(batchId, 1);
        testData.participants(batchId, computing, 3);
        testData.participants(batchId, software, 1);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 3);
        teacher = testData.teacherUser(teacherId);
        admin = testData.admin("root-admin");
    }

    protected static TopicRequest request(String title, Integer capacity, Long... majorIds) {
        return new TopicRequest(title, "熟悉 Java", "应用开发", "教师自拟", "研究内容", capacity,
                majorIds.length == 0 ? null : List.of(majorIds));
    }

    protected long draft(int capacity) {
        return topicService.save(teacher, batchId, request("题目", capacity)).getId();
    }

    /** The teacher's topic in the given state, as if an administrator had reviewed or the teacher had moved it. */
    protected long topicWith(ReviewStatus status, int capacity) {
        long topicId = draft(capacity);
        jdbcTemplate.update("UPDATE topic SET review_status = ?, status_changed_by = ? WHERE id = ?", status.name(),
                status == ReviewStatus.APPROVED || status == ReviewStatus.RETURNED ? admin : teacher, topicId);
        return topicId;
    }

    /** Submitted by the teacher and approved by the administrator, so with major quotas and application limits. */
    protected long approvedTopic(int capacity) {
        long topicId = draft(capacity);
        topicService.submit(teacher, topicId);
        topicService.review(admin, topicId, ReviewDecision.APPROVE, null);
        return topicId;
    }

    protected String statusOf(long topicId) {
        return jdbcTemplate.queryForObject("SELECT review_status FROM topic WHERE id = ?", String.class, topicId);
    }

    /** The window of the topic review is over, but the first round has not begun. */
    protected void endTopicReview() {
        jdbcTemplate.update("UPDATE batch_stage SET end_at = NOW(3)");
    }

    /** Also checks that the rejected request has changed nothing. */
    protected void assertRejected(ErrorCode code, ThrowingCallable request) {
        Object before = testData.businessRows();
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
