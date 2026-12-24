package com.topicmatching.topic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.person.Major;
import com.topicmatching.quota.QuotaService;

class TopicServiceTests extends TopicScenario {

    @Autowired
    private QuotaService quotaService;

    @Test
    @DisplayName("FR-08 新增题目：草稿，容量默认为 1，面向专业默认为全部参与专业，写入流水")
    void createsADraft() {
        testData.major("没有参与学生的专业");

        Topic topic = topicService.save(teacher, batchId, request("题目", null));

        assertThat(topic.getReviewStatus()).isEqualTo(ReviewStatus.DRAFT);
        assertThat(topic.getCapacity()).isEqualTo(1);
        assertThat(topic.getEligibleMajors()).extracting(Major::getName).containsExactly("计算机", "软件");
        assertThat(testData.operationLogs()).containsExactly("CREATE_TOPIC TOPIC " + topic.getId()
                + " by T001 -> {\"status\": \"DRAFT\", \"capacity\": 1}");
    }

    @Test
    @DisplayName("面向专业重复、不存在，或本批次没有参与学生时未填写：VALIDATION_FAILED；没有参与学生时可以指定专业")
    void validatesTheMajors() {
        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> topicService.save(teacher, batchId, request("题目", 1, computing, computing)));
        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> topicService.save(teacher, batchId, request("题目", 1, computing, 0L)));

        jdbcTemplate.update("DELETE FROM batch_student");
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> topicService.save(teacher, batchId, request("题目", 1)));
        assertThat(topicService.save(teacher, batchId, request("题目", 1, software)).getEligibleMajors())
                .extracting(Major::getId).containsExactly(software);
    }

    @Test
    @DisplayName("AC-02 ① 有效题目的容量合计已达教师名额：草稿可以保存，提交审核返回 QUOTA_SUM_EXCEEDED，题目仍为草稿")
    void theTeacherQuotaLimitsTheSubmittedTopics() {
        topicWith(ReviewStatus.PENDING_REVIEW, 1);
        topicWith(ReviewStatus.APPROVED, 2);
        topicWith(ReviewStatus.RETURNED, 3);
        topicWith(ReviewStatus.WITHDRAWN, 3);

        long topicId = draft(1);
        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED, () -> topicService.submit(teacher, topicId));

        assertThat(statusOf(topicId)).isEqualTo("DRAFT");
        assertThat(topicService.listOwn(teacher, batchId).validCapacitySum()).isEqualTo(3);
    }

    @Test
    @DisplayName("BR-07 修改题目：待审核和已通过的题目校验容量合计，草稿和已退回的题目不校验")
    void onlyValidTopicsAreCheckedWhenTheyChange() {
        long pending = topicWith(ReviewStatus.PENDING_REVIEW, 1);
        long approved = topicWith(ReviewStatus.APPROVED, 1);
        long returned = topicWith(ReviewStatus.RETURNED, 1);
        long draft = draft(1);

        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED, () -> topicService.update(teacher, pending, request("题目", 3)));
        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED, () -> topicService.update(teacher, approved, request("题目", 3)));
        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED,
                () -> topicService.update(teacher, pending, request("题目", Integer.MAX_VALUE)));
        topicService.update(teacher, pending, request("题目", 2));
        topicService.update(teacher, returned, request("题目", 9));
        topicService.update(teacher, draft, request("题目", 9));

        assertThat(topicService.listOwn(teacher, batchId).topics()).extracting(TopicResponse::capacity)
                .containsExactly(2, 1, 9, 9);
    }

    @Test
    @DisplayName("AC-03 新增、提交、退回后修改并再次提交、通过后修改：状态依次变化，审核意见可见，每次变化写入流水")
    void followsTheReviewOfATopic() {
        long topicId = draft(1);
        assertThat(topicService.submit(teacher, topicId).getReviewStatus()).isEqualTo(ReviewStatus.PENDING_REVIEW);
        topicService.review(admin, topicId, ReviewDecision.RETURN, "请补充研究内容");

        Topic changed = topicService.update(teacher, topicId, request("新名称", 1, software));
        assertThat(changed.getReviewStatus()).isEqualTo(ReviewStatus.RETURNED);
        assertThat(changed.getTitle()).isEqualTo("新名称");
        assertThat(changed.getEligibleMajors()).extracting(Major::getId).containsExactly(software);
        assertThat(topicService.listOwn(teacher, batchId).topics()).extracting(TopicResponse::reviewComment)
                .containsExactly("请补充研究内容");
        topicService.submit(teacher, topicId);
        topicService.review(admin, topicId, ReviewDecision.APPROVE, null);

        assertThat(topicService.update(teacher, topicId, request("新名称", 2, software)).getReviewStatus())
                .isEqualTo(ReviewStatus.PENDING_REVIEW);
        assertThat(testData.operationLogs()).containsExactly(
                "CREATE_TOPIC TOPIC " + topicId + " by T001 -> {\"status\": \"DRAFT\", \"capacity\": 1}",
                "SUBMIT_TOPIC TOPIC " + topicId
                        + " by T001 {\"status\": \"DRAFT\"} -> {\"status\": \"PENDING_REVIEW\"}",
                "REVIEW_TOPIC TOPIC " + topicId
                        + " by root-admin {\"status\": \"PENDING_REVIEW\"} -> {\"status\": \"RETURNED\"}",
                "SUBMIT_TOPIC TOPIC " + topicId
                        + " by T001 {\"status\": \"RETURNED\"} -> {\"status\": \"PENDING_REVIEW\"}",
                "REVIEW_TOPIC TOPIC " + topicId
                        + " by root-admin {\"status\": \"PENDING_REVIEW\"} -> {\"status\": \"APPROVED\"}",
                "UPDATE_TOPIC TOPIC " + topicId + " by T001 {\"status\": \"APPROVED\", \"capacity\": 1}"
                        + " -> {\"status\": \"PENDING_REVIEW\", \"capacity\": 2}");
    }

    @Test
    @DisplayName("保存没有变化的内容：已通过的题目仍为已通过，不写入数据")
    void savingTheSameContentChangesNothing() {
        long topicId = topicWith(ReviewStatus.APPROVED, 1);
        Object before = testData.businessRows();

        topicService.update(teacher, topicId, request("题目", 1, software, computing));

        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("提交审核的题目须填写要求、类型、来源和研究内容：VALIDATION_FAILED；草稿只须填写名称")
    void aTopicUnderReviewIsComplete() {
        TopicRequest titleOnly = new TopicRequest("题目", null, null, null, " ", 1, null);
        long draft = topicService.save(teacher, batchId, titleOnly).getId();
        long pending = topicWith(ReviewStatus.PENDING_REVIEW, 1);

        assertRejected(ErrorCode.VALIDATION_FAILED, () -> topicService.submit(teacher, draft));
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> topicService.update(teacher, pending, titleOnly));
    }

    @Test
    @DisplayName("TOP-1、TOP-2、TOP-6 时间窗结束后不能新增、修改和提交：STAGE_CLOSED；TOP-7 发布前仍可以撤下")
    void theWindowOfTheTopicReviewIsOver() {
        long draft = draft(1);
        long approved = topicWith(ReviewStatus.APPROVED, 1);
        endTopicReview();

        assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.save(teacher, batchId, request("题目", 1)));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.submit(teacher, draft));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.update(teacher, approved, request("新名称", 1)));
        TeacherTopicsResponse topics = topicService.listOwn(teacher, batchId);
        assertThat(topics.editable()).isFalse();
        assertThat(topics.topicReview()).isNotNull();

        topicService.withdraw(teacher, approved);
        assertThat(statusOf(approved)).isEqualTo("WITHDRAWN");
    }

    @Test
    @DisplayName("AC-49 ① 发布后教师修改题目的任何一项或撤下题目：STAGE_CLOSED，题目不变")
    void publishedTopicsAreLocked() {
        long topicId = topicWith(ReviewStatus.APPROVED, 1);
        testData.stage(roundId, "FILLING");

        for (TopicRequest change : List.of(request("新名称", 1), request("题目", 2), request("题目", 1, software),
                new TopicRequest("题目", "熟悉 C", "应用开发", "教师自拟", "研究内容", 1, null),
                new TopicRequest("题目", "熟悉 Java", "理论研究", "教师自拟", "研究内容", 1, null),
                new TopicRequest("题目", "熟悉 Java", "应用开发", "科研项目", "研究内容", 1, null),
                new TopicRequest("题目", "熟悉 Java", "应用开发", "教师自拟", "其他内容", 1, null))) {
            assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.update(teacher, topicId, change));
        }
        assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.withdraw(teacher, topicId));
        assertThat(topicService.listOwn(teacher, batchId).topicReview()).isNull();
    }

    @Test
    @DisplayName("TOP-6、TOP-7 题目上有录取时不能修改或撤下：INVALID_STATE_TRANSITION")
    void aTopicWithAnAdmissionStays() {
        long topicId = topicWith(ReviewStatus.APPROVED, 2);
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE id = ?", topicId);

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> topicService.update(teacher, topicId, request("新名称", 2)));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> topicService.withdraw(teacher, topicId));
    }

    @Test
    @DisplayName("只能操作本人的题目，在本批次没有名额的教师不能新增：ACCESS_DENIED；题目不存在：NOT_FOUND；批次结束后也是如此")
    void onlyTheTeacherOfTheTopic() {
        long topicId = draft(1);
        long otherId = testData.teacher("T002");
        long other = testData.teacherUser(otherId);
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");

        assertRejected(ErrorCode.ACCESS_DENIED, () -> topicService.save(other, batchId, request("题目", 1)));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> topicService.listOwn(other, batchId));
        testData.teacherQuota(batchId, otherId, 3);
        assertRejected(ErrorCode.ACCESS_DENIED, () -> topicService.update(other, topicId, request("题目", 1)));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> topicService.submit(other, topicId));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> topicService.withdraw(other, topicId));
        assertRejected(ErrorCode.NOT_FOUND, () -> topicService.submit(teacher, topicId + 1));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> topicService.submit(teacher, topicId));
        assertThat(topicService.listOwn(other, batchId).topics()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = ReviewStatus.class, names = {"PENDING_REVIEW", "WITHDRAWN"})
    @DisplayName("题目已由他人改为目标状态：INVALID_STATE_TRANSITION，不按重复请求处理")
    void somebodyElseWasFaster(ReviewStatus status) {
        long topicId = topicWith(status, 1);
        jdbcTemplate.update("UPDATE topic SET status_changed_by = ?", admin);

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> {
            if (status == ReviewStatus.WITHDRAWN) {
                topicService.withdraw(teacher, topicId);
            } else {
                topicService.submit(teacher, topicId);
            }
        });
    }

    @Test
    @DisplayName("管理员调整待审核题目的容量：面向专业已修改时也成功，已有的专业配额等到再次通过时更新")
    void theCapacityOfATopicUnderReviewCanChange() {
        long topicId = testData.topic(batchId, teacherId, 1, computing);
        topicService.update(teacher, topicId, request("题目", 1, software));

        quotaService.updateTopicCapacity(topicId, 3, admin);

        assertThat(topicService.listOwn(teacher, batchId).topics()).extracting(TopicResponse::capacity)
                .containsExactly(3);
        assertThat(jdbcTemplate.queryForList("SELECT CONCAT(major_id, ' ', effective_quota) FROM topic_major_quota",
                String.class)).isEqualTo(List.of(computing + " 1"));
        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED, () -> quotaService.updateTopicCapacity(topicId, 4, admin));
    }
}
