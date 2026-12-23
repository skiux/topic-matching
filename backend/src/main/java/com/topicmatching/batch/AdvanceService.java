package com.topicmatching.batch;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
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
 * Moves a batch from one stage to the next. So far there is the first step only: the review of the topics ends,
 * the approved topics are published and the first round begins (DS-1). The other steps belong to milestone M4.
 *
 * <p>Everything happens under the exclusive lock on the batch. Other writes either finish before and are taken
 * into account, or find the new stage.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdvanceService {

    private static final StageRef TOPIC_REVIEW = new StageRef(null, Stage.TOPIC_REVIEW);
    private static final StageRef FIRST_FILLING = new StageRef(1, Stage.FILLING);

    private final RoundMapper roundMapper;
    private final BatchGuard batchGuard;
    private final BatchService batchService;
    private final RoundService roundService;
    private final TopicService topicService;
    private final QuotaService quotaService;
    private final QuotaOverviewService quotaOverviewService;
    private final ReconciliationService reconciliationService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdvancePreviewResponse getPreview(long roundId) {
        Round round = roundService.get(roundId);
        requireFirstStep(round, batchService.get(round.getBatchId()), TOPIC_REVIEW);
        return AdvancePreviewResponse.of(TOPIC_REVIEW, FIRST_FILLING,
                topicService.countUnapproved(round.getBatchId()), quotaOverviewService.getSupply(round.getBatchId()));
    }

    /**
     * @param from               the stage in which the administrator believes the batch to be
     * @param confirmationReason why to go on in spite of warnings; null or blank if they have not been confirmed
     */
    @WriteTransaction
    public BatchDetails advance(long roundId, StageRef from, String confirmationReason, long actorId) {
        long batchId = roundService.get(roundId).getBatchId();
        batchGuard.lockExclusive(batchId);
        Round round = roundService.get(roundId);
        BatchDetails batch = batchService.get(batchId);
        if (from.equals(TOPIC_REVIEW) && round.getRoundNo() == 1 && FIRST_FILLING.equals(batch.currentStage())
                && Objects.equals(round.getStageChangedBy(), actorId)) {
            return batch;
        }
        requireFirstStep(round, batch, from);
        requireConsistentData(batchId);

        topicService.withdrawUnapproved(batchId);
        quotaService.saveParticipantCounts(batchId);
        quotaService.recalculateMajorQuotas(batchId);
        List<MajorSupply> warnings = checkSupply(quotaOverviewService.getSupply(batchId), confirmationReason);

        BatchSchedule schedule = batch.schedule().advance(FIRST_FILLING, clock.instant());
        roundMapper.deleteStages(batchId);
        schedule.stages().forEach(window -> roundMapper.insertStage(batchId, window));
        round.setStatus(RoundStatus.IN_PROGRESS);
        round.setStage(Stage.FILLING);
        round.setStageChangedBy(actorId);
        roundMapper.updateProgress(round);

        Map<String, Object> after = new HashMap<>(Map.of("stage", FIRST_FILLING, "stages", schedule.stages()));
        if (!warnings.isEmpty()) {
            after.put("shortMajors", warnings.stream().map(major -> Map.of("majorId", major.majorId(),
                    "freePlaces", major.freePlaces(), "unmatched", major.unmatched())).toList());
        }
        operationLogService.save(OperationLog.builder().batchId(batchId).roundId(roundId).actorId(actorId)
                .action(OperationType.ADVANCE_STAGE).entityType(EntityType.ROUND).entityId(roundId)
                .before(Map.of("stage", from, "stages", batch.schedule().stages())).after(after)
                .reason(warnings.isEmpty() ? null : confirmationReason).build());
        return batchService.get(batchId);
    }

    private static void requireFirstStep(Round round, BatchDetails batch, StageRef from) {
        if (round.getRoundNo() != 1 || !from.equals(TOPIC_REVIEW) || !TOPIC_REVIEW.equals(batch.currentStage())) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "批次的阶段已有变化，请刷新后重试");
        }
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

    /** Returns the majors with too few places if the administrator has confirmed them (BR-08). */
    private static List<MajorSupply> checkSupply(Supply supply, String confirmationReason) {
        if (!supply.isSufficient()) {
            throw new BusinessException(ErrorCode.SUPPLY_INSUFFICIENT, "全部题目的可录名额少于未匹配的学生，请先调整名额或题目",
                    List.of(new ErrorItem(null, places("合计", supply.freePlaces(), supply.unmatched()))));
        }
        List<MajorSupply> shortMajors = supply.majors().stream().filter(major -> !major.isSufficient()).toList();
        if (!shortMajors.isEmpty() && (confirmationReason == null || confirmationReason.isBlank())) {
            throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "部分专业的可录名额少于未匹配的学生，确认并填写原因后可以继续",
                    shortMajors.stream().map(major -> new ErrorItem(null,
                            places(major.majorName(), major.freePlaces(), major.unmatched()))).toList());
        }
        return shortMajors;
    }

    private static String places(String name, long freePlaces, long unmatched) {
        return name + "：可录名额 " + freePlaces + " / 未匹配人数 " + unmatched;
    }
}
