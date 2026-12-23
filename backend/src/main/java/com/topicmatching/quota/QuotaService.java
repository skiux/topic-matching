package com.topicmatching.quota;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;

import lombok.RequiredArgsConstructor;

/**
 * Sets teacher quotas, topic capacities and major quotas. None of them may fall below the number of
 * places already taken (BR-15), and the capacities of a teacher's topics together may not exceed the
 * teacher's quota (BR-07).
 */
@Service
@RequiredArgsConstructor
public class QuotaService {

    private final QuotaMapper quotaMapper;
    private final BatchGuard batchGuard;
    private final OperationLogService operationLogService;
    private final Clock clock;

    /**
     * Creates the major quotas and application limits of a topic that has just been approved. They must
     * exist before they are used, because creating rows on demand leads to gap lock deadlocks
     * (docs/design/database.md, section 4).
     */
    @Transactional
    public void saveForApprovedTopic(long topicId) {
        TopicCapacity topic = getTopic(topicId);
        calculateQuotas(topicId, topic.getBatchId(), topic.getCapacity())
                .forEach((majorId, quota) -> quotaMapper.insertMajorQuota(topicId, majorId, quota));
        quotaMapper.insertApplicationLimits(topicId);
    }

    @Transactional(readOnly = true)
    public long getTeacherId(long topicId) {
        return getTopic(topicId).getTeacherId();
    }

    /** Read without locks: an admission checks the places again when it takes them. */
    @Transactional(readOnly = true)
    public TopicPlaces getPlaces(long batchId, long topicId, long majorId) {
        TopicPlaces places = quotaMapper.selectPlaces(topicId, majorId);
        if (places == null || places.getBatchId() != batchId) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return places;
    }

    /** Empty if the teacher does not belong to the batch (decision 0019, item 5). */
    @Transactional(readOnly = true)
    public Optional<TeacherQuota> getTeacherQuota(long batchId, long teacherId) {
        return Optional.ofNullable(quotaMapper.selectTeacherQuota(batchId, teacherId));
    }

    /** The capacities of the teacher's topics that are pending review or approved. */
    @Transactional(readOnly = true)
    public long getValidCapacitySum(long batchId, long teacherId) {
        return quotaMapper.selectValidCapacitySum(batchId, teacherId, null);
    }

    /** Guards the sum of the capacities of the teacher's topics; to be called before a topic is locked. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockTeacherQuota(long batchId, long teacherId) {
        quotaMapper.selectTeacherQuotaForUpdate(batchId, teacherId);
    }

    /**
     * Checks that the topic can be pending review or approved with this capacity (BR-07). Call it while the
     * teacher's quota is locked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireWithinTeacherQuota(long batchId, long teacherId, long topicId, int capacity) {
        requireSumWithinQuota(quotaMapper.selectValidCapacitySum(batchId, teacherId, topicId) + capacity,
                quotaMapper.selectTeacherQuota(batchId, teacherId).getCapacity());
    }

    @WriteTransaction
    public void updateTeacherQuota(long batchId, long teacherId, int capacity, long actorId) {
        if (quotaMapper.selectTeacherQuota(batchId, teacherId) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        batchGuard.lockShared(batchId);
        TeacherQuota quota = quotaMapper.selectTeacherQuotaForUpdate(batchId, teacherId);
        if (capacity == quota.getCapacity()) {
            return;
        }
        requireNotBelowOccupied("教师名额", capacity, quota.getOccupied());
        requireSumWithinQuota(quotaMapper.selectValidCapacitySum(batchId, teacherId, null), capacity);

        quotaMapper.updateTeacherCapacity(batchId, teacherId, capacity);
        operationLogService.save(OperationLog.builder()
                .batchId(batchId).actorId(actorId).action(OperationType.UPDATE_TEACHER_QUOTA)
                .entityType(EntityType.TEACHER_QUOTA).entityId(teacherId)
                .before(Map.of("capacity", quota.getCapacity())).after(Map.of("capacity", capacity))
                .build());
    }

    /**
     * Also recalculates the major quotas and lowers overrides to the new capacity (decision 0019, item 6). The
     * quotas of a topic under review stay as they are: its majors can have changed, and the approval brings
     * them up to date.
     */
    @WriteTransaction
    public void updateTopicCapacity(long topicId, int capacity, long actorId) {
        TopicCapacity topic = getTopic(topicId);
        long batchId = topic.getBatchId();
        batchGuard.lockShared(batchId);
        // Locked before the topic, because it guards the sum of the capacities
        TeacherQuota teacherQuota = quotaMapper.selectTeacherQuotaForUpdate(batchId, topic.getTeacherId());
        topic = lockValidTopic(topicId);
        if (capacity == topic.getCapacity()) {
            return;
        }
        requireNotBelowOccupied("题目容量", capacity, topic.getOccupied());
        if (topic.isApproved()) {
            updateMajorQuotas(topicId, batchId, capacity);
        }
        long otherTopics = quotaMapper.selectValidCapacitySum(batchId, topic.getTeacherId(), topicId);
        requireSumWithinQuota(otherTopics + capacity, teacherQuota.getCapacity());

        quotaMapper.updateTopicCapacity(topicId, capacity);
        operationLogService.save(OperationLog.builder()
                .batchId(batchId).actorId(actorId).action(OperationType.UPDATE_TOPIC_CAPACITY)
                .entityType(EntityType.TOPIC).entityId(topicId).topicId(topicId)
                .before(Map.of("capacity", topic.getCapacity())).after(Map.of("capacity", capacity))
                .build());
    }

    /** @param override replaces the calculated quota; null returns to the calculated one */
    @WriteTransaction
    public void updateMajorQuotaOverride(long topicId, long majorId, Integer override, String reason, long actorId) {
        TopicCapacity topic = getTopic(topicId);
        long batchId = topic.getBatchId();
        if (getPlaces(batchId, topicId, majorId).getMajorPlaces() == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        // Checked twice: an invalid value is reported before a closed batch, but only the lock keeps the capacity
        requireWithinCapacity(override, topic.getCapacity());
        batchGuard.lockShared(batchId);
        topic = lockValidTopic(topicId);
        MajorQuota quota = quotaMapper.selectMajorQuotasForUpdate(topicId).stream()
                .filter(row -> row.getMajorId() == majorId).findFirst().orElseThrow();
        if (Objects.equals(override, quota.getOverrideQuota())) {
            return;
        }
        requireWithinCapacity(override, topic.getCapacity());
        Map<String, Integer> before = quota.state();
        quota.setOverrideQuota(override);
        quota.setOverrideBy(override == null ? null : actorId);
        quota.setOverrideAt(override == null ? null : clock.instant());
        quota.setOverrideReason(override == null ? null : reason);
        requireNotBelowOccupied("专业配额", quota.effectiveQuota(), quota.getOccupied());

        quotaMapper.updateMajorQuota(topicId, quota);
        operationLogService.save(overrideLog(batchId, topicId, quota, before)
                .actorId(actorId).reason(reason).build());
    }

    private void updateMajorQuotas(long topicId, long batchId, int capacity) {
        Map<Long, Integer> calculated = calculateQuotas(topicId, batchId, capacity);
        List<MajorQuota> quotas = quotaMapper.selectMajorQuotasForUpdate(topicId);
        for (MajorQuota quota : quotas) {
            Map<String, Integer> before = quota.state();
            quota.setCalculatedQuota(calculated.get(quota.getMajorId()));
            boolean lowered = quota.getOverrideQuota() != null && quota.getOverrideQuota() > capacity;
            if (lowered) {
                quota.setOverrideQuota(capacity);
            }
            requireNotBelowOccupied("按新容量计算的专业配额", quota.effectiveQuota(), quota.getOccupied());
            quotaMapper.updateMajorQuota(topicId, quota);
            if (lowered) {
                operationLogService.save(overrideLog(batchId, topicId, quota, before).build());
            }
        }
    }

    private OperationLog.OperationLogBuilder overrideLog(long batchId, long topicId, MajorQuota quota,
            Map<String, Integer> before) {
        return OperationLog.builder()
                .batchId(batchId).action(OperationType.OVERRIDE_MAJOR_QUOTA)
                .entityType(EntityType.MAJOR_QUOTA).entityId(quota.getMajorId()).topicId(topicId)
                .before(before).after(quota.state());
    }

    private Map<Long, Integer> calculateQuotas(long topicId, long batchId, int capacity) {
        Map<Long, Integer> participants = quotaMapper.selectParticipantCounts(batchId).stream()
                .collect(Collectors.toMap(MajorCount::getMajorId, MajorCount::getParticipants));
        return MajorQuotas.calculate(capacity, quotaMapper.selectEligibleMajors(topicId), participants);
    }

    /** The batch and the teacher of a topic never change, so they can be read before anything is locked. */
    private TopicCapacity getTopic(long topicId) {
        TopicCapacity topic = quotaMapper.selectTopic(topicId);
        if (topic == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return topic;
    }

    private TopicCapacity lockValidTopic(long topicId) {
        TopicCapacity topic = quotaMapper.selectTopicForUpdate(topicId);
        if (!topic.isValid()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
        return topic;
    }

    private static void requireWithinCapacity(Integer override, int capacity) {
        if (override != null && override > capacity) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "专业配额不能高于题目容量（" + capacity + "）");
        }
    }

    private static void requireNotBelowOccupied(String name, int value, int occupied) {
        if (value < occupied) {
            throw new BusinessException(ErrorCode.CAPACITY_BELOW_OCCUPIED,
                    name + "不能低于已占用的数量（" + occupied + "）");
        }
    }

    private static void requireSumWithinQuota(long capacitySum, int teacherQuota) {
        if (capacitySum > teacherQuota) {
            throw new BusinessException(ErrorCode.QUOTA_SUM_EXCEEDED,
                    "该教师题目的容量之和（" + capacitySum + "）将超过教师名额（" + teacherQuota + "）");
        }
    }
}
