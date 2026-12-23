package com.topicmatching.batch;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.application.ApplicationService;
import com.topicmatching.batch.AdvancePreviewResponse.SupplyResponse;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.ApplicationLimitService;
import com.topicmatching.quota.MajorSupply;
import com.topicmatching.quota.QuotaOverviewService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.Supply;
import com.topicmatching.reconciliation.ReconciliationService;
import com.topicmatching.reconciliation.Violation;
import com.topicmatching.topic.TopicService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Moves a batch from one stage to the next, up to the end of the filling stage of the allocation round (FR-04),
 * and does what belongs to the change (BR-12).
 *
 * <p>Everything happens under the exclusive lock on the batch. Other writes either finish before and are taken
 * into account, or find the new stage.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdvanceService {

    /** In the business log if the administrator has confirmed that there are too few places. */
    private static final String SHORT_MAJORS = "shortMajors";

    private final RoundMapper roundMapper;
    private final SettlementMapper settlementMapper;
    private final BatchGuard batchGuard;
    private final BatchService batchService;
    private final RoundService roundService;
    private final TopicService topicService;
    private final QuotaService quotaService;
    private final QuotaOverviewService quotaOverviewService;
    private final ApplicationLimitService applicationLimitService;
    private final PersonService personService;
    private final ApplicationService applicationService;
    private final AdmissionService admissionService;
    private final ReconciliationService reconciliationService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    /** @param roundId the round to which the next stage belongs */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdvancePreviewResponse getPreview(long roundId) {
        Round round = roundService.get(roundId);
        long batchId = round.getBatchId();
        BatchDetails batch = batchService.get(batchId);
        StageRef present = batch.currentStage();
        StageRef next = present == null ? null : batch.schedule().next(present);
        requireRound(round, next);
        return new AdvancePreviewResponse(present, next,
                present.stage() == Stage.TOPIC_REVIEW ? topicService.countUnapproved(batchId) : 0,
                applicationService.countUndecided(roundId, present.stage().processedRank()),
                next.stage() == Stage.CLOSED ? admissionService.countUnconfirmed(roundId) : 0,
                next.stage() == Stage.FILLING ? SupplyResponse.of(quotaOverviewService.getSupply(batchId)) : null);
    }

    /**
     * @param roundId            the round to which the next stage belongs
     * @param from               the stage in which the administrator believes the batch to be
     * @param confirmationReason why to go on in spite of warnings; null if they have not been confirmed
     */
    @WriteTransaction
    public BatchDetails advance(long roundId, StageRef from, String confirmationReason, long actorId) {
        long batchId = roundService.get(roundId).getBatchId();
        batchGuard.lockExclusive(batchId);
        Round round = roundService.get(roundId);
        BatchDetails batch = batchService.get(batchId);
        StageRef next = batch.schedule().next(from);
        requireRound(round, next);
        if (isIn(batch, next) && Objects.equals(round.getStageChangedBy(), actorId)) {
            return batch;
        }
        if (!from.equals(batch.currentStage())) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "批次的阶段已有变化，请刷新后重试");
        }
        requireConsistentData(batchId);

        Map<String, Object> after = new HashMap<>(changeData(round, from.stage(), next.stage(), confirmationReason));
        boolean closes = next.stage() == Stage.CLOSED;
        Instant now = clock.instant();
        BatchSchedule schedule = closes || next.stage() == Stage.PREF_CLOSED
                ? batch.schedule().end(from, now)
                : batch.schedule().advance(next, now);
        roundMapper.updateStages(batchId, schedule.stages());
        round.setStatus(closes ? RoundStatus.CLOSED : RoundStatus.IN_PROGRESS);
        round.setStage(next.stage());
        round.setStageChangedBy(actorId);
        roundMapper.updateProgress(round);

        after.putAll(Map.of("stage", next, "stages", schedule.stages()));
        operationLogService.save(OperationLog.builder().batchId(batchId).roundId(roundId).actorId(actorId)
                .action(OperationType.ADVANCE_STAGE).entityType(EntityType.ROUND).entityId(roundId)
                .before(Map.of("stage", from, "stages", batch.schedule().stages())).after(after)
                .reason(after.containsKey(SHORT_MAJORS) ? confirmationReason : null).build());
        if (closes) {
            settlementMapper.insert(batchId, roundId, now);
            skipNeedlessAllocation(batch.schedule().rounds().get(round.getRoundNo()));
        }
        return batchService.get(batchId);
    }

    /** Whether the batch has just come to the stage; the end of the last round may include skipping the allocation. */
    private static boolean isIn(BatchDetails batch, StageRef stage) {
        StageRef present = batch.currentStage();
        return stage.equals(present) || present != null && present.stage() == Stage.SKIPPED
                && stage.equals(new StageRef(present.roundNo() - 1, Stage.CLOSED));
    }

    /**
     * There is no allocation if nobody is left after the last dual selection round (AS-7).
     *
     * @param next the round after the one that has been closed
     */
    private void skipNeedlessAllocation(Round next) {
        if (next.getRoundType() != RoundType.ALLOCATION || personService.hasUnmatched(next.getBatchId())) {
            return;
        }
        next.setStatus(RoundStatus.CLOSED);
        next.setStage(Stage.SKIPPED);
        roundMapper.updateProgress(next);
        operationLogService.save(OperationLog.builder().batchId(next.getBatchId()).roundId(next.getId())
                .action(OperationType.ADVANCE_STAGE).entityType(EntityType.ROUND).entityId(next.getId())
                .after(Map.of("stage", new StageRef(next.getRoundNo(), Stage.SKIPPED))).build());
    }

    /** @param next the next stage of the batch; null if there is none */
    private static void requireRound(Round round, StageRef next) {
        if (next == null || !Objects.equals(next.roundNo(), round.getRoundNo())) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "批次的阶段已有变化，请刷新后重试");
        }
    }

    /** What the system does when a stage ends and the next one begins; returns what the business log records. */
    private Map<String, Object> changeData(Round round, Stage from, Stage next, String confirmationReason) {
        long batchId = round.getBatchId();
        boolean firstRound = round.getRoundNo() == 1;
        return switch (next) {
            case FILLING -> {
                if (firstRound) {
                    topicService.withdrawUnapproved(batchId);
                    quotaService.saveParticipantCounts(batchId);
                    quotaService.recalculateMajorQuotas(batchId);
                }
                yield checkSupply(quotaOverviewService.getSupply(batchId), firstRound, confirmationReason);
            }
            case PREF_FILLING -> {
                int limit = Objects.requireNonNullElseGet(round.getDefaultApplicationLimit(),
                        () -> personService.countParticipants(batchId));
                applicationLimitService.saveMissing(round.getId(), limit);
                yield Map.of("applicationLimit", limit);
            }
            case PROCESSING_1, PREF_CLOSED ->
                    Map.of("renumberedApplications", applicationService.updateRanks(round.getId()));
            case PROCESSING_2, PROCESSING_3, CONFIRMING -> Map.of("returnedApplications",
                    applicationService.returnUndecided(batchId, round.getId(), from.processedRank()));
            case CLOSED -> Map.of("cancelledAdmissions", admissionService.cancelUnconfirmed(round.getId()));
            default -> throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        };
    }

    private void requireConsistentData(long batchId) {
        List<Violation> violations = reconciliationService.listViolations(batchId);
        if (!violations.isEmpty()) {
            log.error("Batch {} breaks invariants: {}", batchId, violations);
            throw new BusinessException(ErrorCode.RECONCILIATION_FAILED, "数据核对不一致，不能推进，请联系系统维护人员",
                    violations.stream().map(violation -> new ErrorItem(null,
                            "核对项 " + violation.check() + "：" + violation.details())).toList());
        }
    }

    /**
     * Compares the free places with the participants who need one (BR-08). They have to be enough for the first
     * round in total; everything else is a warning, which the administrator can confirm.
     */
    private static Map<String, Object> checkSupply(Supply supply, boolean firstRound, String confirmationReason) {
        ErrorItem total = places("合计", supply.freePlaces(), supply.unmatched());
        if (firstRound && !supply.isSufficient()) {
            throw new BusinessException(ErrorCode.SUPPLY_INSUFFICIENT, "全部题目的可录名额少于未匹配的学生，请先调整名额或题目",
                    List.of(total));
        }
        List<MajorSupply> shortMajors = supply.majors().stream().filter(major -> !major.isSufficient()).toList();
        if (supply.isSufficient() && shortMajors.isEmpty()) {
            return Map.of();
        }
        if (confirmationReason == null) {
            List<ErrorItem> warnings = new ArrayList<>(shortMajors.stream()
                    .map(major -> places(major.majorName(), major.freePlaces(), major.unmatched())).toList());
            if (!supply.isSufficient()) {
                warnings.add(0, total);
            }
            throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "可录名额少于未匹配的学生，确认并填写原因后可以继续", warnings);
        }
        return Map.of("freePlaces", supply.freePlaces(), "unmatched", supply.unmatched(), SHORT_MAJORS,
                shortMajors.stream().map(major -> Map.of("majorId", major.majorId(),
                        "freePlaces", major.freePlaces(), "unmatched", major.unmatched())).toList());
    }

    private static ErrorItem places(String name, long freePlaces, long unmatched) {
        return new ErrorItem(null, name + "：可录名额 " + freePlaces + " / 未匹配人数 " + unmatched);
    }
}
