package com.topicmatching.quota;

import java.util.Objects;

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

    /** Before a round that has not started is deleted. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeRound(long roundId) {
        applicationLimitMapper.deleteByRound(roundId);
    }
}
