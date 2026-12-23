package com.topicmatching.quota;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.batch.RoundStatus;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;

import lombok.RequiredArgsConstructor;

/** Counts the active applications of a topic in a round against its limit (BR-10). */
@Service
@RequiredArgsConstructor
public class ApplicationLimitService {

    private final ApplicationLimitMapper applicationLimitMapper;
    private final BatchGuard batchGuard;
    private final RoundService roundService;
    private final OperationLogService operationLogService;

    /** Counts one more application. The row stays locked until the end of the transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void occupy(long roundId, long topicId) {
        if (applicationLimitMapper.updateActiveCountUp(roundId, topicId) == 0) {
            throw new BusinessException(ErrorCode.APPLICATION_LIMIT_REACHED);
        }
    }

    /** Counts one application less. For several topics call it in the order of their ids, the locking order. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(long roundId, long topicId) {
        applicationLimitMapper.updateActiveCountDown(roundId, topicId);
    }

    /**
     * Brings the limits of the topics in line with a changed default of a round that has not started. A
     * topic whose limit differs from the old default has a limit of its own and keeps it.
     *
     * @param oldDefault null for a new round, or if the round had no default
     * @param newDefault null for no default; the limits then follow when the round opens
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateDefault(long roundId, Integer oldDefault, Integer newDefault) {
        if (Objects.equals(oldDefault, newDefault)) {
            return;
        }
        if (newDefault == null) {
            applicationLimitMapper.deleteByLimit(roundId, oldDefault);
        } else if (oldDefault == null) {
            applicationLimitMapper.insertMissing(roundId, newDefault);
        } else {
            applicationLimitMapper.updateLimit(roundId, oldDefault, newDefault);
        }
    }

    /** Gives this limit to the topics that have none yet, when an allocation round opens. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveMissing(long roundId, int limit) {
        applicationLimitMapper.insertMissing(roundId, limit);
    }

    /**
     * Gives topics a limit of their own in a round that has not started. In an allocation round without a
     * default that creates the limit, and the other topics still get theirs when the round opens.
     */
    @WriteTransaction
    public void updateLimits(long roundId, List<TopicLimit> limits, long actorId) {
        Items<TopicLimit> items = new Items<>("limits", limits);
        List<Long> topicIds = limits.stream().map(TopicLimit::topicId).toList();
        Round seen = roundService.get(roundId);
        Set<Long> topics = applicationLimitMapper.selectTopicIds(seen.getBatchId(), topicIds);
        items.require(ErrorCode.NOT_FOUND, "topicId",
                item -> topics.contains(item.topicId()) ? null : "本批次没有这道题目");
        items.requireDistinct("topicId", TopicLimit::topicId);
        items.require(ErrorCode.VALIDATION_FAILED, "applicationLimit",
                item -> seen.getRoundNo() == 1 && item.applicationLimit() > Round.MAX_FIRST_APPLICATION_LIMIT
                        ? "第一轮的每题选报上限不能超过 " + Round.MAX_FIRST_APPLICATION_LIMIT : null);

        batchGuard.lockShared(seen.getBatchId());
        Round round = roundService.get(roundId);
        Set<Long> approved = applicationLimitMapper.selectApprovedForUpdate(topicIds);
        Map<Long, Integer> present = applicationLimitMapper.selectLimits(roundId, topicIds).stream()
                .collect(Collectors.toMap(TopicLimitResponse::topicId, TopicLimitResponse::applicationLimit));
        List<TopicLimit> changes = limits.stream()
                .filter(item -> !item.applicationLimit().equals(present.get(item.topicId())))
                .sorted(Comparator.comparing(TopicLimit::topicId)).toList();
        if (changes.isEmpty()) {
            return;
        }
        if (round.getStatus() != RoundStatus.NOT_STARTED) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED,
                    "第 " + round.getRoundNo() + " 轮的填报已经开始，不能再修改选报上限");
        }
        items.require(ErrorCode.INVALID_STATE_TRANSITION, "topicId",
                item -> approved.contains(item.topicId()) ? null : "题目未通过审核或已撤下");

        for (TopicLimit change : changes) {
            applicationLimitMapper.insertOrUpdateLimit(roundId, change);
            Integer before = present.get(change.topicId());
            operationLogService.save(OperationLog.builder()
                    .batchId(round.getBatchId()).roundId(roundId).actorId(actorId)
                    .action(OperationType.UPDATE_APPLICATION_LIMIT)
                    .entityType(EntityType.APPLICATION_LIMIT).entityId(change.topicId()).topicId(change.topicId())
                    .before(before == null ? null : Map.of("applicationLimit", before))
                    .after(Map.of("applicationLimit", change.applicationLimit()))
                    .build());
        }
    }

    @Transactional(readOnly = true)
    public List<TopicLimitResponse> listLimits(long roundId, List<Long> topicIds) {
        return applicationLimitMapper.selectLimits(roundId, topicIds);
    }

    /** Before a round that has not started is deleted. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeRound(long roundId) {
        applicationLimitMapper.deleteByRound(roundId);
    }
}
