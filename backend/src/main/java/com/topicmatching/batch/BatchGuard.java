package com.topicmatching.batch;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * Locks the batch as the first step of every business write (docs/design/concurrency.md, section 1).
 * A transaction must not ask for the exclusive lock after the shared one: two of them would block
 * each other.
 */
@Component
@RequiredArgsConstructor
public class BatchGuard {

    private final BatchMapper batchMapper;

    /** For ordinary writes, which can run at the same time. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Batch lockShared(long batchId) {
        return open(batchMapper.selectByIdForShare(batchId));
    }

    /** For stage changes and other operations on the whole batch. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Batch lockExclusive(long batchId) {
        return open(batchMapper.selectByIdForUpdate(batchId));
    }

    /** For reads, which need no lock and are possible after the end of the batch too. */
    @Transactional(readOnly = true)
    public void requireExists(long batchId) {
        if (batchMapper.selectById(batchId) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    private static Batch open(Batch batch) {
        if (batch == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (batch.getStatus() == BatchStatus.CLOSED) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED);
        }
        return batch;
    }
}
