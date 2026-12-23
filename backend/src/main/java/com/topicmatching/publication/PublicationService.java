package com.topicmatching.publication;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
import com.topicmatching.person.PersonService;
import com.topicmatching.user.Role;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/** Results that everybody in the batch can read (FR-06). */
@Service
@RequiredArgsConstructor
public class PublicationService {

    private final PublicationMapper publicationMapper;
    private final BatchGuard batchGuard;
    private final BatchService batchService;
    private final RoundService roundService;
    private final PersonService personService;
    private final OperationLogService operationLogService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /**
     * Publishes the confirmed results of a dual selection round. The exclusive lock keeps the admissions and the
     * number of the version from changing meanwhile.
     */
    @WriteTransaction
    public PublicationResponse saveForRound(long roundId, long actorId) {
        long batchId = roundService.get(roundId).getBatchId();
        batchGuard.lockExclusive(batchId);
        Round round = roundService.get(roundId);
        if (round.getRoundType() != RoundType.DUAL_SELECTION) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "调剂结果在最终公示中发布");
        }
        if (round.getStatus() != RoundStatus.CLOSED) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED, "本轮结算完成后才能发布公示");
        }
        PublicationContent content =
                new PublicationContent(publicationMapper.selectAdmissions(batchId, roundId), null);
        Publication latest = publicationMapper.selectLatest(batchId, roundId);
        return publish(batchId, roundId, content, latest, latest != null && content.equals(read(latest)), actorId);
    }

    /** Publishes the results of the whole batch, once every participant has a topic or has been excluded. */
    @WriteTransaction
    public PublicationResponse saveFinal(long batchId, long actorId) {
        batchGuard.lockExclusive(batchId);
        requireSettled(batchId);
        PublicationContent content = new PublicationContent(publicationMapper.selectAdmissions(batchId, null),
                publicationMapper.countAllocationRuns(batchId));
        Publication latest = publicationMapper.selectLatest(batchId, null);
        // A change that has been taken back also needs a new version, see requireFinal
        boolean upToDate = latest != null && content.equals(read(latest)) && !hasChangedSince(latest);
        return publish(batchId, null, content, latest, upToDate, actorId);
    }

    /**
     * Refuses to end the batch unless its final results have been published after the last change of an admission
     * (decision 0019, item 2). Call it while the batch is locked exclusively.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireFinal(long batchId) {
        requireSettled(batchId);
        Publication latest = publicationMapper.selectLatest(batchId, null);
        if (latest == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "请先发布最终公示");
        }
        if (hasChangedSince(latest)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "最终公示之后录取有变化，请先发布新的最终公示");
        }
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

    private void requireSettled(long batchId) {
        if (!roundService.isAllocationClosed(batchId) || personService.hasUnsettled(batchId)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "调剂结束、且每名参与学生都已有录取或已退出后，才能发布最终公示和结束批次");
        }
    }

    private boolean hasChangedSince(Publication publication) {
        return publicationMapper.selectAdmissionsChangedSince(publication.getBatchId(),
                publication.getPublishedAt());
    }

    /**
     * Saves a new version, or returns the latest one to the administrator who has published it already.
     *
     * @param roundId  null for the final results
     * @param latest   null if nothing has been published yet
     * @param upToDate whether the latest version shows the present results
     */
    private PublicationResponse publish(long batchId, Long roundId, PublicationContent content, Publication latest,
            boolean upToDate, long actorId) {
        if (upToDate) {
            if (latest.getPublisherId() != actorId) {
                throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "结果没有变化，不需要再次发布");
            }
            return response(latest);
        }
        Publication publication = new Publication();
        publication.setBatchId(batchId);
        publication.setRoundId(roundId);
        publication.setVersionNo(latest == null ? 1 : latest.getVersionNo() + 1);
        publication.setContentSnapshot(jsonMapper.writeValueAsString(content));
        publication.setPublishedAt(clock.instant());
        publication.setPublisherId(actorId);
        publicationMapper.insert(publication);
        operationLogService.save(OperationLog.builder().batchId(batchId).roundId(roundId).actorId(actorId)
                .action(OperationType.PUBLISH_RESULTS)
                .entityType(EntityType.PUBLICATION).entityId(publication.getId())
                .after(Map.of("versionNo", publication.getVersionNo(), "admissions", content.admissions().size()))
                .build());
        return response(publication);
    }

    private PublicationResponse response(Publication publication) {
        PublicationContent content = read(publication);
        return new PublicationResponse(publicationMapper.selectSummary(publication.getId()),
                content.allocationRuns(), content.admissions());
    }

    private PublicationContent read(Publication publication) {
        return jsonMapper.readValue(publication.getContentSnapshot(), PublicationContent.class);
    }
}
