package com.topicmatching.allocation;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.allocation.algorithm.AllocRsd1;
import com.topicmatching.allocation.algorithm.AllocationDetail;
import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;
import com.topicmatching.allocation.algorithm.AllocationInput;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationSnapshot;
import com.topicmatching.allocation.algorithm.CanonicalJson;
import com.topicmatching.application.ApplicationService;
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
    private final ApplicationService applicationService;
    private final AdmissionService admissionService;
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

        // A topic that was withdrawn after the filling stage has left gaps in the preferences
        int renumbered = applicationService.updateRanks(roundId);
        AllocationInput input = allocationInputLoader.load(round, MatchStatus.UNMATCHED);
        AllocationSnapshot snapshot = new AllocationSnapshot(AllocRsd1.VERSION, input, getSeed(batch));
        List<AllocationDetail> details = AllocRsd1.allocate(snapshot);
        AllocationRun last = allocationMapper.selectLatestRun(roundId);
        AllocationRun run = createRun(snapshot, details);
        run.setRunNo(last == null ? 1 : last.getRunNo() + 1);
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
                "snapshotSha256", run.getSnapshotSha256(), "renumberedApplications", renumbered));
        // The text can have been damaged, which is then why the system has voided that plan
        if (last != null && CanonicalJson.sha256(last.getSnapshotJson()).equals(last.getSnapshotSha256())) {
            after.put("inputDifference", InputDifference.between(parseInput(last), input));
        }
        operationLogService.save(log(run).actorId(actorId).action(OperationType.FREEZE_ALLOCATION)
                .before(Map.of("stage", Stage.PREF_CLOSED)).after(after)
                .reason(confirmed.isEmpty() ? null : confirmationReason).build());
        changePool(run, studentIds(input), MatchStatus.UNMATCHED, MatchStatus.ALLOCATING,
                OperationType.FREEZE_ALLOCATION);
        return run;
    }

    /**
     * Gives the students the topics of the plan (AS-4). If the plan does not fit the present data any more, nobody
     * gets a topic: the system voids the plan, and that is kept although the request is rejected (AS-6).
     *
     * @param runId the plan that the administrator has seen; another administrator can have made a new one since then
     */
    @WriteTransaction(noRollbackFor = SnapshotMismatchException.class)
    public AllocationRun commit(long roundId, long runId, long actorId) {
        Batch batch = batchGuard.lockExclusive(roundService.get(roundId).getBatchId());
        long batchId = batch.getId();
        Round round = roundService.get(roundId);
        requireNotCommitted(roundId);
        AllocationRun run = allocationMapper.selectRunByStatus(roundId, AllocationRunStatus.PLANNED);
        if (run == null) {
            throw new BusinessException(ErrorCode.ALLOCATION_NOT_READY, "没有可以提交的方案，请先冻结");
        }
        if (run.getId() != runId) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "方案已由其他管理员作废并重新生成，请查看新的方案");
        }
        reconciliationService.requireConsistent(batchId);
        AllocationInput present = allocationInputLoader.load(round, MatchStatus.ALLOCATING);
        Map<String, Object> mismatch = findMismatch(run, batch, present);
        if (!mismatch.isEmpty()) {
            discard(run, round, studentIds(present), null, null, mismatch);
            throw new SnapshotMismatchException();
        }

        List<AllocationDetail> details = allocationMapper.selectDetails(run.getId());
        details.stream().filter(detail -> detail.topicId() != null).forEach(detail -> admissionService.allocate(
                batchId, roundId, detail.studentId(), detail.teacherId(), detail.topicId(), detail.applicationId()));
        allocationMapper.updateAdmissionIds(run.getId());
        changePool(run, details.stream().filter(detail -> detail.topicId() == null)
                        .map(AllocationDetail::studentId).toList(),
                MatchStatus.ALLOCATING, MatchStatus.MANUAL, OperationType.COMMIT_ALLOCATION);
        int cancelled = applicationService.cancelPreferences(batchId, roundId);

        run.setStatus(AllocationRunStatus.COMMITTED);
        run.setCommittedBy(actorId);
        run.setCommittedAt(clock.instant());
        end(run);
        roundService.updateAllocationStage(round, Stage.COMMITTED, actorId);
        operationLogService.save(log(run).actorId(actorId).action(OperationType.COMMIT_ALLOCATION)
                .before(Map.of("stage", Stage.FROZEN, "status", AllocationRunStatus.PLANNED))
                .after(Map.of("stage", Stage.COMMITTED, "status", AllocationRunStatus.COMMITTED,
                        "preferences", run.getPreferenceCount(), "random", run.getRandomCount(),
                        "unassigned", run.getUnassignedCount(), "cancelledPreferences", cancelled)).build());
        return run;
    }

    /** The administrator gives the plan up (AS-5) and can then change the data and freeze the round again. */
    @WriteTransaction
    public AllocationRun voidPlan(long runId, String reason, long actorId) {
        long batchId = getRun(runId).getBatchId();
        batchGuard.lockExclusive(batchId);
        AllocationRun run = getRun(runId);
        if (run.getStatus() == AllocationRunStatus.VOIDED && Objects.equals(run.getVoidedBy(), actorId)) {
            return run;
        }
        if (run.getStatus() != AllocationRunStatus.PLANNED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "只能作废尚未提交的方案");
        }
        List<Long> pool = allocationInputMapper.selectStudents(batchId, MatchStatus.ALLOCATING).stream()
                .map(Student::studentId).toList();
        discard(run, roundService.get(run.getRoundId()), pool, actorId, reason, null);
        return run;
    }

    /**
     * The round is as it was before it was frozen (RUN-3).
     *
     * @param pool    the students who are still in the pool
     * @param actorId null for the system, which has a mismatch instead of a reason
     */
    private void discard(AllocationRun run, Round round, List<Long> pool, Long actorId, String reason,
            Map<String, Object> mismatch) {
        String reasonCode = mismatch == null ? null : ErrorCode.ALLOCATION_SNAPSHOT_MISMATCH.name();
        run.setStatus(AllocationRunStatus.VOIDED);
        run.setVoidedBy(actorId);
        run.setVoidedAt(clock.instant());
        run.setVoidReason(mismatch == null ? reason : reasonCode);
        end(run);
        roundService.updateAllocationStage(round, Stage.PREF_CLOSED, actorId);

        Map<String, Object> after = new HashMap<>(Map.of("stage", Stage.PREF_CLOSED,
                "status", AllocationRunStatus.VOIDED));
        if (mismatch != null) {
            after.put("mismatch", mismatch);
        }
        operationLogService.save(log(run).actorId(actorId).action(OperationType.VOID_ALLOCATION)
                .before(Map.of("stage", Stage.FROZEN, "status", AllocationRunStatus.PLANNED)).after(after)
                .reasonCode(reasonCode).reason(reason).build());
        changePool(run, pool, MatchStatus.ALLOCATING, MatchStatus.UNMATCHED, OperationType.VOID_ALLOCATION);
    }

    /** What does not fit the plan any more (docs/design/allocation.md, section 5.3); empty if everything does. */
    private Map<String, Object> findMismatch(AllocationRun run, Batch batch, AllocationInput present) {
        Map<String, Object> mismatch = new HashMap<>();
        if (!Objects.equals(batch.getRandomSeed(), run.getSeed())) {
            mismatch.put("batchSeed", batch.getRandomSeed());
        }
        String snapshotSha256 = CanonicalJson.sha256(run.getSnapshotJson());
        if (!snapshotSha256.equals(run.getSnapshotSha256())) {
            mismatch.put("snapshotSha256", snapshotSha256);
        } else if (!CanonicalJson.inputSha256(present).equals(run.getInputSha256())) {
            mismatch.put("input", InputDifference.between(parseInput(run), present));
        }
        List<Student> unmatched = allocationInputMapper.selectStudents(batch.getId(), MatchStatus.UNMATCHED);
        if (!unmatched.isEmpty()) {
            mismatch.put("unmatched", unmatched);
        }
        return mismatch;
    }

    private void end(AllocationRun run) {
        if (allocationMapper.updateEnd(run) != 1) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
    }

    private AllocationRun getRun(long runId) {
        AllocationRun run = allocationMapper.selectRun(runId);
        if (run == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return run;
    }

    private static AllocationInput parseInput(AllocationRun run) {
        return CanonicalJson.parse(run.getSnapshotJson()).input();
    }

    private static List<Long> studentIds(AllocationInput input) {
        return input.students().stream().map(Student::studentId).toList();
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

    /**
     * Changes the match status of students in the pool, with an entry in the business log for each of them.
     *
     * @param students all participants with the first status
     */
    private void changePool(AllocationRun run, List<Long> students, MatchStatus from, MatchStatus to,
            OperationType action) {
        int changed = personService.updateMatchStatuses(run.getBatchId(), from, to);
        if (changed != students.size()) {
            throw new IllegalStateException(changed + " students instead of " + students.size());
        }
        operationLogService.saveAll(students.stream().map(studentId -> OperationLog.builder()
                .batchId(run.getBatchId()).roundId(run.getRoundId()).action(action)
                .entityType(EntityType.PARTICIPANT).entityId(studentId).studentId(studentId)
                .before(Map.of("status", from)).after(Map.of("status", to)).build()).toList());
    }

    private static OperationLog.OperationLogBuilder log(AllocationRun run) {
        return OperationLog.builder().batchId(run.getBatchId()).roundId(run.getRoundId())
                .entityType(EntityType.ALLOCATION_RUN).entityId(run.getId());
    }
}
