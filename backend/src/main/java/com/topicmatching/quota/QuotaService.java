package com.topicmatching.quota;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.RoundService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;

import lombok.RequiredArgsConstructor;

/**
 * Sets topic capacities and major quotas. None of them may fall below the number of places already taken
 * (BR-15), and the capacities of a teacher's topics together may not exceed the teacher's quota (BR-07).
 */
@Service
@RequiredArgsConstructor
public class QuotaService {

    private final QuotaMapper quotaMapper;
    private final BatchGuard batchGuard;
    private final RoundService roundService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    /**
     * Creates the major quotas and application limits of a topic that has just been approved, or brings them
     * up to date if it had been approved before. They must exist before they are used, because creating rows
     * on demand leads to gap lock deadlocks (docs/design/database.md, section 4).
     */
    @Transactional
    public void saveForApprovedTopic(long topicId) {
        TopicCapacity topic = getTopic(topicId);
        updateMajorQuotas(topicId, topic.getBatchId(), topic.getCapacity());
        quotaMapper.insertMissingApplicationLimits(topicId);
    }

    /**
     * Freezes the participants per major when the first round begins (BR-08). Later changes of the participants
     * do not change the quotas any more.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveParticipantCounts(long batchId) {
        quotaMapper.insertParticipantCounts(batchId, clock.instant());
    }

    /**
     * Calculates the major quotas of all approved topics again after the participants have changed (decision
     * 0019, item 18). The caller holds the exclusive lock on the batch, so nothing else has to be locked. An
     * override stays in force; its calculated quota is kept up to date for the case that it is taken back.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recalculateMajorQuotas(long batchId) {
        Map<Long, Integer> participants = getParticipantCounts(batchId);
        Map<Long, List<TopicMajorQuota>> topics = quotaMapper.selectApprovedTopicQuotas(batchId).stream()
                .collect(Collectors.groupingBy(TopicMajorQuota::getTopicId, TreeMap::new, Collectors.toList()));
        List<TopicMajorQuota> changed = new ArrayList<>();
        List<ErrorItem> errors = new ArrayList<>();
        topics.forEach((topicId, quotas) -> {
            Set<Long> majors = quotas.stream().map(MajorQuota::getMajorId).collect(Collectors.toSet());
            Map<Long, Integer> calculated =
                    MajorQuotas.calculate(quotas.get(0).getCapacity(), majors, participants);
            for (TopicMajorQuota quota : quotas) {
                int present = quota.getCalculatedQuota();
                quota.setCalculatedQuota(calculated.get(quota.getMajorId()));
                if (quota.getCalculatedQuota() != present) {
                    changed.add(quota);
                }
                if (quota.effectiveQuota() < quota.getOccupied()) {
                    errors.add(new ErrorItem(null, "题目“" + quota.getTitle() + "”对“" + quota.getMajorName()
                            + "”的配额将为 " + quota.effectiveQuota() + "，低于已占用的 " + quota.getOccupied()));
                }
            }
        });
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.CAPACITY_BELOW_OCCUPIED,
                    "名单变化后重算的专业配额将低于已占用的数量，请先覆盖这些配额", errors);
        }
        changed.forEach(quotaMapper::updateCalculatedQuota);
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

    /** For a request of the teacher, who belongs to the batches with a quota only (decision 0019, item 5). */
    @Transactional(readOnly = true)
    public TeacherQuota getTeacherQuota(long batchId, long teacherId) {
        TeacherQuota quota = quotaMapper.selectTeacherQuota(batchId, teacherId);
        if (quota == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "您在本批次没有教师名额");
        }
        return quota;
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
        topic = quotaMapper.selectTopicForUpdate(topicId);
        if (capacity == topic.getCapacity()) {
            return;
        }
        roundService.requireNotFrozen(batchId);
        if (capacity < topic.getCapacity() && roundService.isRoundInProgress(batchId)) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED, "轮次进行中不能调减题目容量");
        }
        if (!topic.isValid()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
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

    /** Majors that are not listed keep their quota. */
    @WriteTransaction
    public void updateOverrides(long topicId, List<MajorOverride> overrides, String reason, long actorId) {
        Items<MajorOverride> items = new Items<>("overrides", overrides);
        TopicCapacity seen = getTopic(topicId);
        long batchId = seen.getBatchId();
        Set<Long> eligible = quotaMapper.selectEligibleMajors(topicId);
        items.require(ErrorCode.NOT_FOUND, "majorId",
                item -> eligible.contains(item.majorId()) ? null : "题目不面向该专业");
        items.requireDistinct("majorId", MajorOverride::majorId);
        // Checked twice: an invalid value is reported before a closed batch, but only the lock keeps the capacity
        requireWithinCapacity(items, seen.getCapacity());

        batchGuard.lockShared(batchId);
        TopicCapacity topic = quotaMapper.selectTopicForUpdate(topicId);
        Map<Long, MajorQuota> quotas = quotaMapper.selectMajorQuotasForUpdate(topicId).stream()
                .collect(Collectors.toMap(MajorQuota::getMajorId, Function.identity()));
        if (!overrides.stream().allMatch(item -> quotas.containsKey(item.majorId()))) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "题目通过审核后才有专业配额");
        }
        List<MajorOverride> changes = overrides.stream()
                .filter(item -> !Objects.equals(item.overrideQuota(), quotas.get(item.majorId()).getOverrideQuota()))
                .toList();
        if (changes.isEmpty()) {
            return;
        }
        roundService.requireNotFrozen(batchId);
        boolean onlyRaise = roundService.isRoundInProgress(batchId);
        items.require(ErrorCode.STAGE_CLOSED, "overrideQuota", item -> {
            MajorQuota quota = quotas.get(item.majorId());
            return onlyRaise && quota.effectiveQuota(item.overrideQuota()) < quota.effectiveQuota()
                    ? "轮次进行中不能调减专业配额" : null;
        });
        if (!topic.isApproved()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
        requireWithinCapacity(items, topic.getCapacity());
        items.require(ErrorCode.CAPACITY_BELOW_OCCUPIED, "overrideQuota", item -> {
            MajorQuota quota = quotas.get(item.majorId());
            return quota.effectiveQuota(item.overrideQuota()) < quota.getOccupied()
                    ? "专业配额不能低于已占用的数量（" + quota.getOccupied() + "）" : null;
        });

        for (MajorOverride change : changes) {
            MajorQuota quota = quotas.get(change.majorId());
            Map<String, Integer> before = quota.state();
            boolean removed = change.overrideQuota() == null;
            quota.setOverrideQuota(change.overrideQuota());
            quota.setOverrideBy(removed ? null : actorId);
            quota.setOverrideAt(removed ? null : clock.instant());
            quota.setOverrideReason(removed ? null : reason);
            quotaMapper.updateMajorQuota(topicId, quota);
            operationLogService.save(overrideLog(batchId, topicId, quota, before)
                    .actorId(actorId).reason(reason).build());
        }
    }

    /** Brings the rows in line with the capacity and the eligible majors. */
    private void updateMajorQuotas(long topicId, long batchId, int capacity) {
        Map<Long, Integer> calculated = calculateQuotas(topicId, batchId, capacity);
        List<MajorQuota> quotas = quotaMapper.selectMajorQuotasForUpdate(topicId);
        for (MajorQuota quota : quotas) {
            // Leaves the majors that have no row yet
            Integer newQuota = calculated.remove(quota.getMajorId());
            if (newQuota == null) {
                quotaMapper.deleteMajorQuota(topicId, quota.getMajorId());
                continue;
            }
            Map<String, Integer> before = quota.state();
            quota.setCalculatedQuota(newQuota);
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
        calculated.forEach((majorId, quota) -> quotaMapper.insertMajorQuota(topicId, majorId, quota));
    }

    private OperationLog.OperationLogBuilder overrideLog(long batchId, long topicId, MajorQuota quota,
            Map<String, Integer> before) {
        return OperationLog.builder()
                .batchId(batchId).action(OperationType.OVERRIDE_MAJOR_QUOTA)
                .entityType(EntityType.MAJOR_QUOTA).entityId(quota.getMajorId()).topicId(topicId)
                .before(before).after(quota.state());
    }

    private Map<Long, Integer> calculateQuotas(long topicId, long batchId, int capacity) {
        return MajorQuotas.calculate(capacity, quotaMapper.selectEligibleMajors(topicId),
                getParticipantCounts(batchId));
    }

    private Map<Long, Integer> getParticipantCounts(long batchId) {
        return quotaMapper.selectParticipantCounts(batchId).stream()
                .collect(Collectors.toMap(MajorCount::getMajorId, MajorCount::getParticipants));
    }

    /** The batch and the teacher of a topic never change, so they can be read before anything is locked. */
    private TopicCapacity getTopic(long topicId) {
        TopicCapacity topic = quotaMapper.selectTopic(topicId);
        if (topic == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return topic;
    }

    private static void requireWithinCapacity(Items<MajorOverride> items, int capacity) {
        items.require(ErrorCode.VALIDATION_FAILED, "overrideQuota",
                item -> item.overrideQuota() != null && item.overrideQuota() > capacity
                        ? "专业配额不能高于题目容量（" + capacity + "）" : null);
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
