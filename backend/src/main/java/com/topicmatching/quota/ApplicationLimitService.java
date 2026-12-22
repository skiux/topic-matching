package com.topicmatching.quota;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/** Counts the active applications of a topic in a round against its limit (BR-10). */
@Service
@RequiredArgsConstructor
public class ApplicationLimitService {

    private final ApplicationLimitMapper applicationLimitMapper;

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
}
