package com.topicmatching.batch;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.quota.ApplicationLimitService;
import com.topicmatching.user.Role;

import lombok.RequiredArgsConstructor;

/** Batches and their configuration (FR-01). */
@Service
@RequiredArgsConstructor
public class BatchService {

    private final BatchMapper batchMapper;
    private final RoundMapper roundMapper;
    private final BatchGuard batchGuard;
    private final ApplicationLimitService applicationLimitService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    /** The batches that the user can open: all of them for administrators, otherwise those the user belongs to. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<BatchDetails> list(long userId, Role role) {
        return select(userId, role).stream().map(batch -> load(batch.getId())).toList();
    }

    /** Refuses users who cannot open the batch, see {@link #list}. */
    @Transactional(readOnly = true)
    public void requireAccess(long batchId, long userId, Role role) {
        if (select(userId, role).stream().noneMatch(batch -> batch.getId() == batchId)) {
            throw new BusinessException(role == Role.ADMIN ? ErrorCode.NOT_FOUND : ErrorCode.ACCESS_DENIED);
        }
    }

    /** From one snapshot, because the batch, its rounds and its windows are read one after the other. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BatchDetails get(long batchId) {
        return load(batchId);
    }

    /**
     * Creates a draft from the template.
     *
     * @param actorId null for the system
     */
    @WriteTransaction
    public BatchDetails save(String name, int dualSelectionRounds, Instant topicReviewStartAt, Long actorId) {
        BatchSchedule schedule = BatchSchedule.create(dualSelectionRounds, topicReviewStartAt);
        Batch batch = new Batch();
        batch.setName(name);
        batch.setStatus(BatchStatus.DRAFT);
        batch.setCreatedAt(clock.instant());
        batchMapper.insert(batch);
        store(batch.getId(), List.of(), schedule);

        Map<String, Object> after = new HashMap<>(schedule.state());
        after.put("status", BatchStatus.DRAFT);
        operationLogService.save(log(batch.getId(), actorId, OperationType.CREATE_BATCH).after(after).build());
        return new BatchDetails(batch, schedule);
    }

    /** @param windows see {@link BatchSchedule#change} */
    @WriteTransaction
    public BatchDetails updateRounds(long batchId, List<RoundSettings> dualSelection, RoundSettings allocation,
            List<StageWindow> windows, long actorId) {
        // Tried without the lock first, because invalid settings are reported before a closed batch
        load(batchId).schedule().change(dualSelection, allocation, windows);
        Batch batch = batchGuard.lockExclusive(batchId);
        BatchSchedule before = load(batchId).schedule();
        BatchSchedule after = before.change(dualSelection, allocation, windows);
        before.requireMayBecome(after, batch.getStatus() != BatchStatus.DRAFT);

        if (!after.state().equals(before.state())) {
            store(batchId, before.rounds(), after);
            operationLogService.save(log(batchId, actorId, OperationType.UPDATE_ROUNDS)
                    .before(before.state()).after(after.state()).build());
        }
        return new BatchDetails(batch, after);
    }

    /** BAT-1: the review of the topics begins. */
    @WriteTransaction
    public BatchDetails start(long batchId, long actorId) {
        Batch batch = batchGuard.lockExclusive(batchId);
        BatchSchedule schedule = load(batchId).schedule();
        if (batch.getStatus() == BatchStatus.IN_PROGRESS) {
            if (!Objects.equals(batch.getStartedBy(), actorId)) {
                throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
            }
            return new BatchDetails(batch, schedule);
        }
        schedule.check();

        Map<String, Object> before = new HashMap<>(Map.of("status", BatchStatus.DRAFT));
        Map<String, Object> after = new HashMap<>(Map.of("status", BatchStatus.IN_PROGRESS));
        BatchSchedule started = schedule.start(clock.instant());
        if (!started.stages().equals(schedule.stages())) {
            roundMapper.updateStages(batchId, started.stages());
            before.put("stages", schedule.stages());
            after.put("stages", started.stages());
        }
        batch.setStatus(BatchStatus.IN_PROGRESS);
        batch.setStartedBy(actorId);
        batchMapper.updateStatus(batch);
        operationLogService.save(
                log(batchId, actorId, OperationType.START_BATCH).before(before).after(after).build());
        return new BatchDetails(batch, started);
    }

    /** Fixes the seed of the allocation (decision 0010, item 2). Part of the first freeze. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveRandomSeed(long batchId, long seed) {
        if (batchMapper.updateRandomSeed(batchId, seed) != 1) {
            throw new IllegalStateException("Batch " + batchId + " has a seed already");
        }
    }

    /**
     * Lets the present stage end later, also when its time is over but the administrator has not gone on. All
     * later stages move by the same time (decision 0011, item 7; decision 0019, item 12).
     *
     * @param stage the stage in which the administrator believes the batch to be
     */
    @WriteTransaction
    public BatchDetails extendStage(long batchId, StageRef stage, Instant endAt, String reason, long actorId) {
        // Before the lock, because an invalid time is reported before a closed batch and a wrong stage
        BatchSchedule.requirePlausible(endAt);
        Instant end = endAt.truncatedTo(ChronoUnit.MILLIS);
        requireLater(end, clock.instant());

        batchGuard.lockExclusive(batchId);
        BatchDetails batch = load(batchId);
        Instant present = batch.stageEndAt();
        if (present == null || !stage.equals(batch.currentStage())) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "只能延长有截止时间的当前阶段，请刷新后重试");
        }
        if (end.equals(present)) {
            return batch;
        }
        requireLater(end, present);

        BatchSchedule after = batch.schedule().extend(stage, end);
        roundMapper.updateStages(batchId, after.stages());
        operationLogService.save(log(batchId, actorId, OperationType.EXTEND_STAGE)
                .before(Map.of("stage", stage, "stages", batch.schedule().stages()))
                .after(Map.of("stage", stage, "stages", after.stages())).reason(reason).build());
        return new BatchDetails(batch.batch(), after);
    }

    private static void requireLater(Instant endAt, Instant than) {
        if (!endAt.isAfter(than)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "新的截止时间须晚于原来的截止时间和现在的时间",
                    List.of(new ErrorItem("endAt", "须晚于原来的截止时间和现在的时间")));
        }
    }

    private List<Batch> select(long userId, Role role) {
        return switch (role) {
            case ADMIN -> batchMapper.selectAll();
            case TEACHER -> batchMapper.selectByTeacherUser(userId);
            case STUDENT -> batchMapper.selectByStudentUser(userId);
        };
    }

    private BatchDetails load(long batchId) {
        Batch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return new BatchDetails(batch,
                new BatchSchedule(roundMapper.selectByBatch(batchId), roundMapper.selectStages(batchId)));
    }

    /** Also sets the ids of new rounds and keeps the application limits of the topics in step with the rounds. */
    private void store(long batchId, List<Round> present, BatchSchedule schedule) {
        Map<Long, Round> old = present.stream().collect(Collectors.toMap(Round::getId, Function.identity()));
        List<Long> kept = schedule.rounds().stream().map(Round::getId).toList();
        roundMapper.deleteStages(batchId);
        old.keySet().stream().filter(roundId -> !kept.contains(roundId)).forEach(roundId -> {
            applicationLimitService.removeRound(roundId);
            roundMapper.delete(roundId);
        });

        // From the last one, because the allocation round has to give its number to a new round
        for (int index = kept.size() - 1; index >= 0; index--) {
            Round round = schedule.rounds().get(index);
            Integer oldLimit = null;
            if (round.getId() == null) {
                roundMapper.insert(batchId, round);
            } else {
                oldLimit = old.get(round.getId()).getDefaultApplicationLimit();
                roundMapper.update(round);
            }
            applicationLimitService.updateDefault(round.getId(), oldLimit, round.getDefaultApplicationLimit());
        }
        schedule.stages().forEach(window -> roundMapper.insertStage(batchId, window));
    }

    private static OperationLog.OperationLogBuilder log(long batchId, Long actorId, OperationType action) {
        return OperationLog.builder().batchId(batchId).actorId(actorId).action(action)
                .entityType(EntityType.BATCH).entityId(batchId);
    }
}
