package com.topicmatching.topic;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.application.ApplicationService;
import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.StageService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.person.Major;
import com.topicmatching.person.MajorResponse;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.TeacherQuota;

import lombok.RequiredArgsConstructor;

/**
 * The topics: teachers maintain their own ones (FR-08), administrators review and withdraw them (FR-03). A topic
 * that is pending review or approved counts towards the teacher's quota; the row of the quota guards the sum
 * (BR-07).
 */
@Service
@RequiredArgsConstructor
public class TopicService {

    private final TopicMapper topicMapper;
    private final BatchGuard batchGuard;
    private final StageService stageService;
    private final PersonService personService;
    private final QuotaService quotaService;
    private final ApplicationService applicationService;
    private final OperationLogService operationLogService;

    /** From one snapshot, so that the sum of the capacities belongs to the topics. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TeacherTopicsResponse listOwn(long userId, long batchId) {
        long teacherId = personService.getTeacherId(userId);
        TeacherQuota quota = getQuota(batchId, teacherId);
        return new TeacherTopicsResponse(stageService.isTopicReviewOpen(batchId),
                stageService.getTopicReview(batchId).orElse(null),
                quota.getCapacity(), quota.getOccupied(), quotaService.getValidCapacitySum(batchId, teacherId),
                personService.listMajors(batchId).stream().map(MajorResponse::of).toList(),
                topicMapper.selectByTeacher(batchId, teacherId).stream().map(TopicResponse::of).toList());
    }

    /** Creates a draft (TOP-1). */
    @WriteTransaction
    public Topic save(long userId, long batchId, TopicRequest request) {
        long teacherId = personService.getTeacherId(userId);
        getQuota(batchId, teacherId);
        TopicRequest complete = request.withMajors(getMajorIds(batchId, request));
        batchGuard.lockShared(batchId);
        requireReviewOpen(batchId);

        Topic topic = new Topic();
        topic.setBatchId(batchId);
        topic.setTeacherId(teacherId);
        topic.setReviewStatus(ReviewStatus.DRAFT);
        topic.setStatusChangedBy(userId);
        setContent(topic, complete);
        topicMapper.insert(topic);
        topicMapper.insertEligibleMajors(topic.getId(), complete.eligibleMajorIds());
        operationLogService.save(log(topic, userId, OperationType.CREATE_TOPIC).after(state(topic)).build());
        return topicMapper.selectById(topic.getId());
    }

    /** Replaces the content. An approved topic has to be reviewed again (TOP-6); the other states stay. */
    @WriteTransaction
    public Topic update(long userId, long topicId, TopicRequest request) {
        Topic topic = getOwn(userId, topicId);
        TopicRequest changed = request.withMajors(getMajorIds(topic.getBatchId(), request));
        requireCompleteIfValid(topic, changed);

        topic = lock(topic);
        requireReviewOpen(topic.getBatchId());
        requireNotWithdrawn(topic);
        requireNoAdmission(topic);
        if (changed.equals(TopicRequest.of(topic))) {
            return topic;
        }
        requireCompleteIfValid(topic, changed);
        if (topic.getReviewStatus().isValid()) {
            quotaService.requireWithinTeacherQuota(topic.getBatchId(), topic.getTeacherId(), topicId,
                    changed.capacity());
        }

        Map<String, Object> before = state(topic);
        setContent(topic, changed);
        if (topic.getReviewStatus() == ReviewStatus.APPROVED) {
            topic.setReviewStatus(ReviewStatus.PENDING_REVIEW);
            topic.setStatusChangedBy(userId);
        }
        topicMapper.update(topic);
        topicMapper.deleteEligibleMajors(topicId);
        topicMapper.insertEligibleMajors(topicId, changed.eligibleMajorIds());
        // The log has no texts, so a change that touches nothing else leaves no entry
        if (!state(topic).equals(before)) {
            operationLogService.save(log(topic, userId, OperationType.UPDATE_TOPIC)
                    .before(before).after(state(topic)).build());
        }
        return topicMapper.selectById(topicId);
    }

    /** Hands a draft or returned topic in for review (TOP-2, TOP-5). */
    @WriteTransaction
    public Topic submit(long userId, long topicId) {
        Topic topic = getOwn(userId, topicId);
        TopicRequest.of(topic).requireComplete();

        topic = lock(topic);
        if (topic.hasBeenBroughtTo(ReviewStatus.PENDING_REVIEW, userId)) {
            return topic;
        }
        requireReviewOpen(topic.getBatchId());
        if (topic.getReviewStatus() != ReviewStatus.DRAFT && topic.getReviewStatus() != ReviewStatus.RETURNED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
        TopicRequest.of(topic).requireComplete();
        quotaService.requireWithinTeacherQuota(topic.getBatchId(), topic.getTeacherId(), topicId, topic.getCapacity());

        changeStatus(topic, ReviewStatus.PENDING_REVIEW, userId, OperationType.SUBMIT_TOPIC);
        return topic;
    }

    /** Possible until the topics are published, also after the end of the window (TOP-7; BR-02). */
    @WriteTransaction
    public Topic withdraw(long userId, long topicId) {
        Topic topic = lock(getOwn(userId, topicId));
        if (topic.hasBeenBroughtTo(ReviewStatus.WITHDRAWN, userId)) {
            return topic;
        }
        requireNotPublished(topic.getBatchId());
        requireNotWithdrawn(topic);
        requireNoAdmission(topic);

        changeStatus(topic, ReviewStatus.WITHDRAWN, userId, OperationType.WITHDRAW_TOPIC);
        return topic;
    }

    @Transactional(readOnly = true)
    public List<Topic> list(TopicQuery query, PageQuery page) {
        return topicMapper.selectPage(query, page);
    }

    @Transactional(readOnly = true)
    public long count(TopicQuery query) {
        return topicMapper.count(query);
    }

    @Transactional(readOnly = true)
    public Topic get(long topicId) {
        return find(topicId);
    }

    /** An administrator approves or returns a topic, also after the end of the teachers' window (TOP-3, TOP-4). */
    @WriteTransaction
    public Topic review(long adminId, long topicId, ReviewDecision decision, String comment) {
        Topic topic = lock(find(topicId));
        if (topic.hasBeenBroughtTo(decision.getStatus(), adminId)) {
            return topic;
        }
        requireNotPublished(topic.getBatchId());
        if (topic.getReviewStatus() != ReviewStatus.PENDING_REVIEW) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
        if (decision == ReviewDecision.APPROVE) {
            quotaService.requireWithinTeacherQuota(topic.getBatchId(), topic.getTeacherId(), topicId,
                    topic.getCapacity());
        }

        topic.setReviewComment(comment);
        changeStatus(topic, decision.getStatus(), adminId, OperationType.REVIEW_TOPIC);
        if (decision == ReviewDecision.APPROVE) {
            quotaService.saveForApprovedTopic(topicId);
        }
        return topic;
    }

    /**
     * An administrator withdraws a topic, also after its publication; its submitted applications are cancelled
     * (TOP-7, TOP-9). The exclusive lock keeps students from applying for it at the same moment.
     */
    @WriteTransaction
    public Topic withdrawAsAdmin(long adminId, long topicId) {
        long batchId = find(topicId).getBatchId();
        batchGuard.lockExclusive(batchId);
        Topic topic = find(topicId);
        if (topic.hasBeenBroughtTo(ReviewStatus.WITHDRAWN, adminId)) {
            return topic;
        }
        requireNotWithdrawn(topic);
        requireNoAdmission(topic);

        applicationService.cancelForWithdrawnTopic(batchId, topicId);
        changeStatus(topic, ReviewStatus.WITHDRAWN, adminId, OperationType.WITHDRAW_TOPIC);
        return topic;
    }

    @Transactional(readOnly = true)
    public int countUnapproved(long batchId) {
        return topicMapper.countUnapproved(batchId);
    }

    /**
     * Withdraws the topics that have not been approved when the others are published (TOP-8). The caller holds
     * the exclusive lock on the batch.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void withdrawUnapproved(long batchId) {
        topicMapper.selectUnapproved(batchId)
                .forEach(topic -> changeStatus(topic, ReviewStatus.WITHDRAWN, null, OperationType.WITHDRAW_TOPIC));
    }

    private Topic find(long topicId) {
        Topic topic = topicMapper.selectById(topicId);
        if (topic == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return topic;
    }

    private Topic getOwn(long userId, long topicId) {
        long teacherId = personService.getTeacherId(userId);
        Topic topic = find(topicId);
        if (topic.getTeacherId() != teacherId) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        getQuota(topic.getBatchId(), teacherId);
        return topic;
    }

    private TeacherQuota getQuota(long batchId, long teacherId) {
        return quotaService.getTeacherQuota(batchId, teacherId).orElseThrow(
                () -> new BusinessException(ErrorCode.ACCESS_DENIED, "您在本批次没有教师名额，不能维护题目"));
    }

    /** The majors of the request in the order of their ids. */
    private List<Long> getMajorIds(long batchId, TopicRequest request) {
        if (request.eligibleMajorIds() == null) {
            List<Long> all = personService.listMajors(batchId).stream().map(Major::getId).toList();
            if (all.isEmpty()) {
                throw invalidMajors("本批次还没有参与学生，须选择面向专业");
            }
            return all;
        }
        Set<Long> majorIds = new HashSet<>(request.eligibleMajorIds());
        if (majorIds.size() != request.eligibleMajorIds().size()) {
            throw invalidMajors("同一专业出现了多次");
        }
        if (!personService.areMajors(majorIds)) {
            throw invalidMajors("有不存在的专业");
        }
        return majorIds.stream().sorted().toList();
    }

    private static BusinessException invalidMajors(String reason) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, reason,
                List.of(new ErrorItem("eligibleMajorIds", reason)));
    }

    /** Locks in the global order and reads the topic again. */
    private Topic lock(Topic topic) {
        batchGuard.lockShared(topic.getBatchId());
        quotaService.lockTeacherQuota(topic.getBatchId(), topic.getTeacherId());
        topicMapper.selectIdForUpdate(topic.getId());
        return topicMapper.selectById(topic.getId());
    }

    private void requireReviewOpen(long batchId) {
        if (!stageService.isTopicReviewOpen(batchId)) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED);
        }
    }

    private void requireNotPublished(long batchId) {
        if (stageService.getTopicReview(batchId).isEmpty()) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED);
        }
    }

    private static void requireCompleteIfValid(Topic topic, TopicRequest content) {
        if (topic.getReviewStatus().isValid()) {
            content.requireComplete();
        }
    }

    private static void requireNotWithdrawn(Topic topic) {
        if (topic.getReviewStatus() == ReviewStatus.WITHDRAWN) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "题目已撤下");
        }
    }

    private static void requireNoAdmission(Topic topic) {
        if (topic.getOccupied() > 0) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "题目上有录取，须先由管理员解除录取");
        }
    }

    private static void setContent(Topic topic, TopicRequest content) {
        topic.setTitle(content.title());
        topic.setRequirements(content.requirements());
        topic.setTopicType(content.topicType());
        topic.setTopicSource(content.topicSource());
        topic.setContent(content.content());
        topic.setCapacity(content.capacity());
    }

    /** @param userId null for the system */
    private void changeStatus(Topic topic, ReviewStatus status, Long userId, OperationType action) {
        ReviewStatus before = topic.getReviewStatus();
        topic.setReviewStatus(status);
        topic.setStatusChangedBy(userId);
        topicMapper.update(topic);
        operationLogService.save(log(topic, userId, action)
                .before(Map.of("status", before)).after(Map.of("status", status)).build());
    }

    private static Map<String, Object> state(Topic topic) {
        return Map.of("status", topic.getReviewStatus(), "capacity", topic.getCapacity());
    }

    private static OperationLog.OperationLogBuilder log(Topic topic, Long userId, OperationType action) {
        return OperationLog.builder().batchId(topic.getBatchId()).actorId(userId).action(action)
                .entityType(EntityType.TOPIC).entityId(topic.getId()).topicId(topic.getId());
    }
}
