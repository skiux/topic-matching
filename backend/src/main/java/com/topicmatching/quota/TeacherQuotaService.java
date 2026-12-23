package com.topicmatching.quota;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.RoundService;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;

import lombok.RequiredArgsConstructor;

/** Sets how many students the teachers may take (BR-06). */
@Service
@RequiredArgsConstructor
public class TeacherQuotaService {

    private final QuotaMapper quotaMapper;
    private final BatchGuard batchGuard;
    private final RoundService roundService;
    private final OperationLogService operationLogService;

    /** Also for teachers who have no quota in the batch yet. */
    @WriteTransaction
    public void updateAll(long batchId, List<TeacherCapacity> capacities, long actorId) {
        Items<TeacherCapacity> items = new Items<>("quotas", capacities);
        List<Long> teacherIds = capacities.stream().map(TeacherCapacity::teacherId).toList();
        Set<Long> teachers = quotaMapper.selectTeacherIds(teacherIds);
        items.require(ErrorCode.NOT_FOUND, "teacherId",
                item -> teachers.contains(item.teacherId()) ? null : "教师不存在");
        items.requireDistinct("teacherId", TeacherCapacity::teacherId);

        batchGuard.lockShared(batchId);
        Map<Long, TeacherQuota> quotas = new HashMap<>();
        teacherIds.stream().sorted().forEach(teacherId -> quotas.put(teacherId, lockQuota(batchId, teacherId)));

        List<TeacherCapacity> changes = capacities.stream()
                .filter(item -> !Objects.equals(item.capacity(), quotas.get(item.teacherId()).getCapacity())).toList();
        if (changes.isEmpty()) {
            return;
        }
        roundService.requireNotFrozen(batchId);
        boolean onlyRaise = roundService.isRoundInProgress(batchId);
        items.require(ErrorCode.STAGE_CLOSED, "capacity", item -> {
            Integer present = quotas.get(item.teacherId()).getCapacity();
            return onlyRaise && present != null && item.capacity() < present ? "轮次进行中不能调减教师名额" : null;
        });
        items.require(ErrorCode.CAPACITY_BELOW_OCCUPIED, "capacity", item -> {
            int occupied = quotas.get(item.teacherId()).getOccupied();
            return item.capacity() < occupied ? "教师名额不能低于已占用的数量（" + occupied + "）" : null;
        });
        items.require(ErrorCode.QUOTA_SUM_EXCEEDED, "capacity", item -> {
            long sum = quotaMapper.selectValidCapacitySum(batchId, item.teacherId(), null);
            return item.capacity() < sum ? "教师名额不能低于名下有效题目的容量之和（" + sum + "）" : null;
        });

        for (TeacherCapacity item : changes) {
            Integer present = quotas.get(item.teacherId()).getCapacity();
            quotaMapper.updateTeacherCapacity(batchId, item.teacherId(), item.capacity());
            operationLogService.save(OperationLog.builder()
                    .batchId(batchId).actorId(actorId).action(OperationType.UPDATE_TEACHER_QUOTA)
                    .entityType(EntityType.TEACHER_QUOTA).entityId(item.teacherId())
                    .before(present == null ? null : Map.of("capacity", present))
                    .after(Map.of("capacity", item.capacity()))
                    .build());
        }
    }

    /** Creates the row if there is none; another administrator may be doing the same at this moment. */
    private TeacherQuota lockQuota(long batchId, long teacherId) {
        TeacherQuota quota = quotaMapper.selectTeacherQuotaForUpdate(batchId, teacherId);
        if (quota != null) {
            return quota;
        }
        return quotaMapper.insertTeacherQuotaIfMissing(batchId, teacherId) == 1
                ? new TeacherQuota()
                : quotaMapper.selectTeacherQuotaForUpdate(batchId, teacherId);
    }
}
