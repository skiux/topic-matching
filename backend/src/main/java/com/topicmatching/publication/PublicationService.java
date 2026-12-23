package com.topicmatching.publication;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.BatchService;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.batch.RoundStatus;
import com.topicmatching.batch.RoundType;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.user.Role;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/** Results that everybody in the batch can read (FR-06). */
@Service
@RequiredArgsConstructor
class PublicationService {

    private final PublicationMapper publicationMapper;
    private final BatchGuard batchGuard;
    private final BatchService batchService;
    private final RoundService roundService;
    private final OperationLogService operationLogService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /**
     * Publishes the confirmed results of a dual selection round. The exclusive lock keeps the admissions and the
     * number of the version from changing meanwhile.
     */
    @WriteTransaction
    public PublicationResponse save(long roundId, long actorId) {
        batchGuard.lockExclusive(roundService.get(roundId).getBatchId());
        Round round = roundService.get(roundId);
        if (round.getRoundType() != RoundType.DUAL_SELECTION) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "调剂结果在最终公示中发布");
        }
        if (round.getStatus() != RoundStatus.CLOSED) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED, "本轮结算完成后才能发布公示");
        }

        PublicationContent content = new PublicationContent(publicationMapper.selectAdmissions(roundId));
        Publication latest = publicationMapper.selectLatest(roundId);
        if (latest != null && content.equals(read(latest))) {
            if (latest.getPublisherId() != actorId) {
                throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "本轮结果没有变化，不需要再次发布");
            }
            return response(latest);
        }

        Publication publication = new Publication();
        publication.setBatchId(round.getBatchId());
        publication.setRoundId(roundId);
        publication.setVersionNo(latest == null ? 1 : latest.getVersionNo() + 1);
        publication.setContentSnapshot(jsonMapper.writeValueAsString(content));
        publication.setPublishedAt(clock.instant());
        publication.setPublisherId(actorId);
        publicationMapper.insert(publication);
        operationLogService.save(OperationLog.builder().batchId(round.getBatchId()).roundId(roundId).actorId(actorId)
                .action(OperationType.PUBLISH_RESULTS)
                .entityType(EntityType.PUBLICATION).entityId(publication.getId())
                .after(Map.of("versionNo", publication.getVersionNo(), "admissions", content.admissions().size()))
                .build());
        return response(publication);
    }

    /** The publications of the batch, the latest first. */
    @Transactional(readOnly = true)
    public List<PublicationSummaryResponse> list(long batchId, long userId, Role role) {
        batchService.requireAccess(batchId, userId, role);
        return publicationMapper.selectSummaries(batchId);
    }

    @Transactional(readOnly = true)
    public PublicationResponse get(long publicationId, long userId, Role role) {
        Publication publication = publicationMapper.selectById(publicationId);
        if (publication == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        batchService.requireAccess(publication.getBatchId(), userId, role);
        return response(publication);
    }

    private PublicationResponse response(Publication publication) {
        return new PublicationResponse(publicationMapper.selectSummary(publication.getId()),
                read(publication).admissions());
    }

    private PublicationContent read(Publication publication) {
        return jsonMapper.readValue(publication.getContentSnapshot(), PublicationContent.class);
    }
}
