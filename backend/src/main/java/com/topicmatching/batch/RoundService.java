package com.topicmatching.batch;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RoundService {

    private final RoundMapper roundMapper;

    /** The stage can only be relied on while the batch is locked. */
    @Transactional(readOnly = true)
    public Round get(long roundId) {
        Round round = roundMapper.selectById(roundId);
        if (round == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return round;
    }

    /** The round that has started last, even if it is closed; empty before the first one starts. */
    @Transactional(readOnly = true)
    public Optional<Round> getCurrent(long batchId) {
        return Optional.ofNullable(roundMapper.selectCurrent(batchId));
    }

    /** While a round is in progress, quotas and capacities can only be raised (BR-02). */
    @Transactional(readOnly = true)
    public boolean isRoundInProgress(long batchId) {
        return roundMapper.selectRoundInProgress(batchId);
    }

    /** From then on the participants and the major quotas are fixed to a large extent (BR-08). */
    @Transactional(readOnly = true)
    public boolean hasFirstRoundStarted(long batchId) {
        return roundMapper.selectCurrent(batchId) != null;
    }

    /**
     * Refuses a change of what the plan of a frozen allocation was calculated from (decision 0010, item 3). Call it
     * while the batch is locked, before the stage is checked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireNotFrozen(long batchId) {
        if (roundMapper.selectAllocationFrozen(batchId)) {
            throw new BusinessException(ErrorCode.ALLOCATION_FROZEN);
        }
    }

    /**
     * The allocation takes its round to another stage (AS-3 to AS-6). Part of that change, which holds the
     * exclusive lock on the batch.
     *
     * @param actorId null for the system
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateAllocationStage(Round round, Stage stage, Long actorId) {
        round.setStage(stage);
        round.setStatus(stage == Stage.COMMITTED ? RoundStatus.CLOSED : RoundStatus.IN_PROGRESS);
        round.setStageChangedBy(actorId);
        roundMapper.updateProgress(round);
    }

    /** Afterwards the administrator assigns the remaining students by hand. */
    @Transactional(readOnly = true)
    public boolean isAllocationClosed(long batchId) {
        return roundMapper.selectAllocationClosed(batchId);
    }
}
