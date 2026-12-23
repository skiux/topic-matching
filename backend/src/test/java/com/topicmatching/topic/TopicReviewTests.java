package com.topicmatching.topic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.application.ApplicationService;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.quota.MajorOverride;
import com.topicmatching.quota.QuotaService;

/** What administrators do with topics. */
class TopicReviewTests extends TopicScenario {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private AdmissionService admissionService;

    @Test
    @DisplayName("AC-03 审核通过：时间窗结束后也可以，保存意见，生成专业配额和选报限额；发布后 STAGE_CLOSED")
    void approvesATopic() {
        long topicId = topicWith(ReviewStatus.PENDING_REVIEW, 2);
        long other = topicWith(ReviewStatus.PENDING_REVIEW, 1);
        endTopicReview();

        topicService.review(admin, topicId, ReviewDecision.APPROVE, "很好");

        assertThat(topicService.get(topicId).getReviewStatus()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(topicService.get(topicId).getReviewComment()).isEqualTo("很好");
        assertThat(quotasOf(topicId)).containsExactly(computing + " 2", software + " 1");
        assertThat(limitsOf(topicId)).containsExactly("1 6");
        testData.stage(roundId, "FILLING");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.review(admin, other, ReviewDecision.RETURN, null));
    }

    @Test
    @DisplayName("BR-07 审核通过时容量合计超过教师名额：QUOTA_SUM_EXCEEDED，题目仍为待审核；可以退回")
    void theApprovalChecksTheTeacherQuota() {
        long topicId = topicWith(ReviewStatus.PENDING_REVIEW, 2);
        topicWith(ReviewStatus.APPROVED, 2);

        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED,
                () -> topicService.review(admin, topicId, ReviewDecision.APPROVE, null));

        topicService.review(admin, topicId, ReviewDecision.RETURN, "容量过大");
        assertThat(statusOf(topicId)).isEqualTo("RETURNED");
    }

    @Test
    @DisplayName("BR-08 修改后再次通过：按新的容量和面向专业更新配额，截断覆盖值并记入流水，补齐新增轮次的限额")
    void approvesAChangedTopicAgain() {
        long network = testData.major("网络");
        testData.participants(batchId, network, 4);
        long topicId = topicService.save(teacher, batchId, request("题目", 3, computing, software)).getId();
        topicService.submit(teacher, topicId);
        topicService.review(admin, topicId, ReviewDecision.APPROVE, null);
        assertThat(quotasOf(topicId)).containsExactly(computing + " 3", software + " 1");
        quotaService.updateOverrides(topicId, List.of(new MajorOverride(software, 3)), "原因", admin);
        jdbcTemplate.update("UPDATE round_topic_limit SET application_limit = 2");

        topicService.update(teacher, topicId, request("题目", 2, software, network));
        testData.dualSelectionRound(batchId, 2);
        int entries = testData.operationLogs().size();
        topicService.review(admin, topicId, ReviewDecision.APPROVE, null);

        assertThat(quotasOf(topicId)).containsExactly(software + " 1 -> 2", network + " 2");
        assertThat(limitsOf(topicId)).containsExactly("1 2", "2 6");
        assertThat(testData.operationLogs().subList(entries, entries + 2)).containsExactly(
                "REVIEW_TOPIC TOPIC " + topicId
                        + " by root-admin {\"status\": \"PENDING_REVIEW\"} -> {\"status\": \"APPROVED\"}",
                "OVERRIDE_MAJOR_QUOTA MAJOR_QUOTA " + software + " by SYSTEM {\"override\": 3, \"calculated\": 1}"
                        + " -> {\"override\": 2, \"calculated\": 1}");
    }

    @Test
    @DisplayName("AC-49 ②、AC-32 APP-8、TOP-9 发布后撤题：SUBMITTED 的志愿取消并释放计数，其他志愿不变，各写一条流水")
    void withdrawsAPublishedTopic() {
        long topicId = approvedTopic(1);
        long otherTopic = approvedTopic(1);
        testData.stage(roundId, "FILLING");
        long first = apply(newStudent("S001"), topicId);
        long second = apply(newStudent("S002"), topicId);
        long student = newStudent("S003");
        applicationService.withdraw(student, apply(student, topicId));
        apply(student, otherTopic);
        int entries = testData.operationLogs().size();

        topicService.withdrawAsAdmin(admin, topicId);

        assertThat(statusOf(topicId)).isEqualTo("WITHDRAWN");
        assertThat(jdbcTemplate.queryForList("SELECT CONCAT_WS(' ', status, reason_code) FROM application ORDER BY id",
                String.class)).containsExactly("CANCELLED TOPIC_WITHDRAWN", "CANCELLED TOPIC_WITHDRAWN",
                        "WITHDRAWN", "SUBMITTED");
        assertThat(jdbcTemplate.queryForList("SELECT active_count FROM round_topic_limit ORDER BY topic_id",
                Integer.class)).containsExactly(0, 1);
        assertThat(testData.operationLogs().subList(entries, entries + 3)).containsExactly(
                cancelled(first), cancelled(second), "WITHDRAW_TOPIC TOPIC " + topicId
                        + " by root-admin {\"status\": \"APPROVED\"} -> {\"status\": \"WITHDRAWN\"}");
        reconciliation.verify();
        assertRejected(ErrorCode.NOT_FOUND, () -> apply(student, topicId));
    }

    @Test
    @DisplayName("AC-49 ③ 题目上有 PENDING 或 EFFECTIVE 的录取时撤题：INVALID_STATE_TRANSITION；解除后可以撤下")
    void aTopicWithAnAdmissionCannotBeWithdrawn() {
        long topicId = approvedTopic(1);
        testData.stage(roundId, "FILLING");
        long student = newStudent("S001");
        long applicationId = apply(student, topicId);
        testData.stage(roundId, "PROCESSING_1");
        long admissionId = admissionService.admit(teacher, applicationId).getId();

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> topicService.withdrawAsAdmin(admin, topicId));
        testData.stage(roundId, "CONFIRMING");
        admissionService.confirm(student, admissionId);
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> topicService.withdrawAsAdmin(admin, topicId));

        admissionService.revoke(admin, admissionId, "原因");
        topicService.withdrawAsAdmin(admin, topicId);
        assertThat(statusOf(topicId)).isEqualTo("WITHDRAWN");
        reconciliation.verify();
    }

    @Test
    @DisplayName("另一名管理员已作出同样的审核或撤题：INVALID_STATE_TRANSITION；题目不存在：NOT_FOUND；批次已结束：STAGE_CLOSED")
    void conflictsAndUnsuitableObjects() {
        long other = testData.admin("other-admin");
        long approved = approvedTopic(1);
        long withdrawn = draft(1);
        topicService.withdrawAsAdmin(admin, withdrawn);

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> topicService.review(other, approved, ReviewDecision.APPROVE, null));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> topicService.withdrawAsAdmin(other, withdrawn));
        assertRejected(ErrorCode.NOT_FOUND, () -> topicService.review(admin, 0, ReviewDecision.APPROVE, null));
        assertRejected(ErrorCode.NOT_FOUND, () -> topicService.withdrawAsAdmin(admin, 0));

        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");
        assertRejected(ErrorCode.STAGE_CLOSED,
                () -> topicService.review(admin, approved, ReviewDecision.APPROVE, null));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.withdrawAsAdmin(admin, withdrawn));
    }

    @Test
    @DisplayName("题目列表：按状态、教师和关键字（名称、工号、姓名）筛选并分页；已撤下的题目只在按该状态筛选时返回")
    void listsTopics() {
        long otherId = testData.teacher("T002");
        testData.teacherQuota(batchId, otherId, 3);
        long web = topicService.save(teacher, batchId, request("Web 系统", 1)).getId();
        long pending = topicWith(ReviewStatus.PENDING_REVIEW, 1);
        long withdrawn = topicWith(ReviewStatus.WITHDRAWN, 1);
        long others = topicService.save(testData.teacherUser(otherId), batchId, request("算法", 1)).getId();
        long otherBatch = testData.batch();

        assertThat(list(null, null, null)).containsExactly(web, pending, others);
        assertThat(list(ReviewStatus.PENDING_REVIEW, null, null)).containsExactly(pending);
        assertThat(list(ReviewStatus.WITHDRAWN, null, null)).containsExactly(withdrawn);
        assertThat(list(null, otherId, null)).containsExactly(others);
        assertThat(list(null, null, "web")).containsExactly(web);
        assertThat(list(null, null, "t002")).containsExactly(others);
        assertThat(list(null, null, "教师 T001")).containsExactly(web, pending);
        TopicQuery all = new TopicQuery(batchId, null, null, null);
        assertThat(topicService.list(all, new PageQuery(2, 2))).extracting(Topic::getId).containsExactly(others);
        assertThat(topicService.count(all)).isEqualTo(3);
        assertThat(topicService.count(new TopicQuery(otherBatch, null, null, null))).isZero();
    }

    private List<Long> list(ReviewStatus status, Long byTeacher, String keyword) {
        return topicService.list(new TopicQuery(batchId, status, byTeacher, keyword), new PageQuery(null, null))
                .stream().map(Topic::getId).toList();
    }

    /** The account of a new participant. */
    private long newStudent(String studentNo) {
        long studentId = testData.student(studentNo, computing);
        testData.participant(batchId, studentId);
        return testData.studentUser(studentId);
    }

    private long apply(long student, long topicId) {
        return applicationService.save(student, roundId, topicId, null).getId();
    }

    private static String cancelled(long applicationId) {
        return "CANCEL_APPLICATION APPLICATION " + applicationId
                + " by SYSTEM {\"status\": \"SUBMITTED\"} -> {\"status\": \"CANCELLED\"} TOPIC_WITHDRAWN";
    }

    /** The major and its calculated quota, followed by the override if there is one. */
    private List<String> quotasOf(long topicId) {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT(major_id, ' ', CONCAT_WS(' -> ', calculated_quota, override_quota))
                FROM topic_major_quota WHERE topic_id = ? ORDER BY major_id
                """, String.class, topicId);
    }

    /** The number of the round and the limit. */
    private List<String> limitsOf(long topicId) {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT(r.round_no, ' ', l.application_limit)
                FROM round_topic_limit l JOIN selection_round r ON r.id = l.round_id
                WHERE l.topic_id = ? ORDER BY r.round_no
                """, String.class, topicId);
    }
}
