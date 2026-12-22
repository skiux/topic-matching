package com.topicmatching.batch;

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

    /** Afterwards the administrator assigns the remaining students by hand. */
    @Transactional(readOnly = true)
    public boolean isAllocationClosed(long batchId) {
        return roundMapper.selectAllocationClosed(batchId);
    }
}
