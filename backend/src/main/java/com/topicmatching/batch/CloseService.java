package com.topicmatching.batch;

import java.util.Map;

import org.springframework.stereotype.Service;

import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.publication.PublicationService;
import com.topicmatching.reconciliation.ReconciliationService;

import lombok.RequiredArgsConstructor;

/** Ends a batch (BAT-2). It can only be read from then on. */
@Service
@RequiredArgsConstructor
public class CloseService {

    private final BatchMapper batchMapper;
    private final BatchGuard batchGuard;
    private final BatchService batchService;
    private final PublicationService publicationService;
    private final ReconciliationService reconciliationService;
    private final OperationLogService operationLogService;

    /** A repeated request is refused like every other write to a closed batch (decision 0019, item 13). */
    @WriteTransaction
    public BatchDetails close(long batchId, long actorId) {
        Batch batch = batchGuard.lockExclusive(batchId);
        publicationService.requireFinal(batchId);
        reconciliationService.requireConsistent(batchId);

        batch.setStatus(BatchStatus.CLOSED);
        batchMapper.updateStatus(batch);
        operationLogService.save(OperationLog.builder().batchId(batchId).actorId(actorId)
                .action(OperationType.CLOSE_BATCH).entityType(EntityType.BATCH).entityId(batchId)
                .before(Map.of("status", BatchStatus.IN_PROGRESS)).after(Map.of("status", BatchStatus.CLOSED))
                .build());
        return batchService.get(batchId);
    }
}
