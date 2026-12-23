package com.topicmatching.batch;

import java.util.Optional;

import org.springframework.stereotype.Service;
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

    /** Afterwards the administrator assigns the remaining students by hand. */
    @Transactional(readOnly = true)
    public boolean isAllocationClosed(long batchId) {
        return roundMapper.selectAllocationClosed(batchId);
    }
}
