package com.topicmatching.allocation;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.topicmatching.allocation.algorithm.AllocRsd1;
import com.topicmatching.allocation.algorithm.AllocationDetail;
import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;
import com.topicmatching.allocation.algorithm.AllocationInput;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationSnapshot;
import com.topicmatching.allocation.algorithm.CanonicalJson;
import com.topicmatching.batch.Batch;
import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.BatchService;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.batch.Stage;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.person.MatchStatus;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.QuotaOverviewService;
import com.topicmatching.reconciliation.ReconciliationService;

import lombok.RequiredArgsConstructor;

/**
 * Allocates topics to the students whom the dual selection rounds have left over (FR-05; docs/design/allocation.md,
 * section 5). Every step holds the exclusive lock on the batch, so nothing else changes the data meanwhile.
 */
@Service
@RequiredArgsConstructor
public class AllocationService {

    private static final long SEED_BITS = (1L << 48) - 1;

    private final AllocationMapper allocationMapper;
    private final AllocationInputMapper allocationInputMapper;
    private final AllocationInputLoader allocationInputLoader;
    private final BatchGuard batchGuard;
    private final BatchService batchService;
    private final RoundService roundService;
    private final PersonService personService;
    private final QuotaOverviewService quotaOverviewService;
    private final ReconciliationService reconciliationService;
    private final OperationLogService operationLogService;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Saves the input, calculates the plan from it and keeps everything that the plan depends on from being changed
     * (AS-3). The administrator then looks at the plan.
     *
     * @param confirmationReason why to go on in spite of too few places; null if that has not been confirmed
     */
    @WriteTransaction
    public AllocationRun freeze(long roundId, String confirmationReason, long actorId) {
        Batch batch = batchGuard.lockExclusive(roundService.get(roundId).getBatchId());
        Instant startedAt = clock.instant();
        long batchId = batch.getId();
        Round round = roundService.get(roundId);
        requireNotCommitted(roundId);
        if (round.getStage() == Stage.FROZEN) {
            AllocationRun planned = allocationMapper.selectRunByStatus(roundId, AllocationRunStatus.PLANNED);
            if (planned.getTriggeredBy() != actorId) {
                throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "调剂已由其他管理员冻结，请刷新后查看方案");
            }
            return planned;
        }
        if (round.getStage() != Stage.PREF_CLOSED || allocationInputMapper.selectDualSelectionUnfinished(batchId)) {
            throw new BusinessException(ErrorCode.ALLOCATION_NOT_READY, "调剂志愿填报结束后才能冻结");
        }
        reconciliationService.requireConsistent(batchId);
        Map<String, Object> confirmed = quotaOverviewService.getSupply(batchId).requireConfirmed(confirmationReason);

        AllocationInput input = allocationInputLoader.load(round, MatchStatus.UNMATCHED);
        AllocationSnapshot snapshot = new AllocationSnapshot(AllocRsd1.VERSION, input, getSeed(batch));
        List<AllocationDetail> details = AllocRsd1.allocate(snapshot);
        AllocationRun run = createRun(snapshot, details);
        run.setTriggeredBy(actorId);
        run.setStartedAt(startedAt);
        run.setFinishedAt(clock.instant());
        allocationMapper.insertRun(run);
        if (!details.isEmpty()) {
            allocationMapper.insertDetails(run.getId(), details);
        }
        roundService.updateAllocationStage(round, Stage.FROZEN, actorId);

        Map<String, Object> after = new HashMap<>(confirmed);
        after.putAll(Map.of("stage", Stage.FROZEN, "status", AllocationRunStatus.PLANNED, "runNo", run.getRunNo(),
                "poolSize", run.getPoolSize(), "inputSha256", run.getInputSha256(),
                "snapshotSha256", run.getSnapshotSha256()));
        operationLogService.save(log(run).actorId(actorId).action(OperationType.FREEZE_ALLOCATION)
                .before(Map.of("stage", Stage.PREF_CLOSED)).after(after)
                .reason(confirmed.isEmpty() ? null : confirmationReason).build());
        int changed = changePool(run, input.students(), MatchStatus.UNMATCHED, MatchStatus.ALLOCATING,
                OperationType.FREEZE_ALLOCATION);
        if (changed != run.getPoolSize()) {
            throw new IllegalStateException(changed + " students instead of " + run.getPoolSize());
        }
        return run;
    }

    private void requireNotCommitted(long roundId) {
        if (allocationMapper.selectRunByStatus(roundId, AllocationRunStatus.COMMITTED) != null) {
            throw new BusinessException(ErrorCode.ALLOCATION_ALREADY_EXECUTED);
        }
    }

    /** The administrators cannot choose the seed, and every later freeze uses the same one (decision 0010, item 2). */
    private long getSeed(Batch batch) {
        if (batch.getRandomSeed() != null) {
            return batch.getRandomSeed();
        }
        long seed = secureRandom.nextLong() & SEED_BITS;
        batchService.saveRandomSeed(batch.getId(), seed);
        return seed;
    }

    private AllocationRun createRun(AllocationSnapshot snapshot, List<AllocationDetail> details) {
        AllocationInput input = snapshot.input();
        AllocationRun run = new AllocationRun();
        run.setBatchId(input.batchId());
        run.setRoundId(input.roundId());
        run.setRunNo(allocationMapper.countRuns(input.roundId()) + 1);
        run.setStatus(AllocationRunStatus.PLANNED);
        run.setAlgorithmVersion(snapshot.algorithmVersion());
        run.setSeed(snapshot.seed());
        run.setSnapshotJson(CanonicalJson.write(snapshot));
        run.setInputSha256(CanonicalJson.inputSha256(input));
        run.setSnapshotSha256(CanonicalJson.snapshotSha256(snapshot));
        run.setPoolSize(details.size());
        run.setPreferenceCount(count(details, MatchType.ALLOCATION_PREFERENCE));
        run.setRandomCount(count(details, MatchType.ALLOCATION_RANDOM));
        run.setUnassignedCount(count(details, MatchType.UNASSIGNED));
        return run;
    }

    private static int count(List<AllocationDetail> details, MatchType matchType) {
        return (int) details.stream().filter(detail -> detail.matchType() == matchType).count();
    }

    /** Changes the match status of the students in the pool, with an entry in the business log for each of them. */
    private int changePool(AllocationRun run, List<Student> students, MatchStatus from, MatchStatus to,
            OperationType action) {
        operationLogService.saveAll(students.stream().map(student -> OperationLog.builder()
                .batchId(run.getBatchId()).roundId(run.getRoundId()).action(action)
                .entityType(EntityType.PARTICIPANT).entityId(student.studentId()).studentId(student.studentId())
                .before(Map.of("status", from)).after(Map.of("status", to)).build()).toList());
        return personService.updateMatchStatuses(run.getBatchId(), from, to);
    }

    private static OperationLog.OperationLogBuilder log(AllocationRun run) {
        return OperationLog.builder().batchId(run.getBatchId()).roundId(run.getRoundId())
                .entityType(EntityType.ALLOCATION_RUN).entityId(run.getId());
    }
}
