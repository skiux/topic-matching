package com.topicmatching.application;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.person.MatchStatus;
import com.topicmatching.person.Participant;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.ApplicationLimitService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.TopicPlaces;

import lombok.RequiredArgsConstructor;

/**
 * The applications of students (FR-12). If a request breaks several rules, the error follows the order
 * of docs/design/state-machines.md, section 1.5; that is why some things are read before the locks are taken.
 */
@Service
@RequiredArgsConstructor
public class ApplicationService {

    private final ApplicationMapper applicationMapper;
    private final BatchGuard batchGuard;
    private final RoundService roundService;
    private final PersonService personService;
    private final QuotaService quotaService;
    private final ApplicationLimitService applicationLimitService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    /** Submits an application as the student's last choice. The record of a withdrawn one is used again. */
    @WriteTransaction
    public Application save(long userId, long roundId, long topicId, String applyReason) {
        long studentId = personService.getStudentId(userId);
        long batchId = roundService.get(roundId).getBatchId();
        getVisibleTopic(batchId, topicId, personService.getParticipant(batchId, studentId));

        batchGuard.lockShared(batchId);
        Round round = getFillingRound(roundId);
        Participant student = personService.lockParticipant(batchId, studentId);
        student.requireStatus(MatchStatus.UNMATCHED);
        List<Application> all = applicationMapper.selectByStudent(batchId, studentId);
        Application withdrawn = getWithdrawn(all, roundId, topicId);
        TopicPlaces topic = getVisibleTopic(batchId, topicId, student);
        requireMayApply(topic, topicId, all, round);
        applicationLimitService.occupy(roundId, topicId);
        requirePlaces(topic);

        Application application = withdrawn == null ? new Application() : withdrawn;
        application.setRoundId(roundId);
        application.setStudentId(studentId);
        application.setTopicId(topicId);
        application.setPreferenceRank(1 + submitted(all, roundId)
                .mapToInt(Application::getPreferenceRank).max().orElse(0));
        application.setStatus(ApplicationStatus.SUBMITTED);
        application.setApplyReason(applyReason);
        application.setSubmittedAt(clock.instant());
        application.setUpdatedAt(application.getSubmittedAt());
        if (withdrawn == null) {
            applicationMapper.insert(application);
        } else {
            update(application, ApplicationStatus.WITHDRAWN);
        }
        operationLogService.save(log(batchId, application).actorId(userId).action(OperationType.SUBMIT_APPLICATION)
                .before(withdrawn == null ? null : Map.of("status", ApplicationStatus.WITHDRAWN))
                .after(Map.of("status", ApplicationStatus.SUBMITTED)).build());
        return application;
    }

    @WriteTransaction
    public Application withdraw(long userId, long applicationId) {
        long studentId = personService.getStudentId(userId);
        Application application = applicationMapper.selectById(applicationId);
        if (application == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (application.getStudentId() != studentId) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        long roundId = application.getRoundId();
        long batchId = roundService.get(roundId).getBatchId();

        batchGuard.lockShared(batchId);
        personService.lockParticipant(batchId, studentId);
        application = applicationMapper.selectById(applicationId);
        if (application.getStatus() == ApplicationStatus.WITHDRAWN) {
            return application;
        }
        getFillingRound(roundId);
        if (application.getStatus() != ApplicationStatus.SUBMITTED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }

        applicationLimitService.release(roundId, application.getTopicId());
        application.setStatus(ApplicationStatus.WITHDRAWN);
        application.setUpdatedAt(clock.instant());
        update(application, ApplicationStatus.SUBMITTED);
        operationLogService.save(log(batchId, application).actorId(userId).action(OperationType.WITHDRAW_APPLICATION)
                .before(Map.of("status", ApplicationStatus.SUBMITTED))
                .after(Map.of("status", ApplicationStatus.WITHDRAWN)).build());
        return application;
    }

    /**
     * Ranks the student's submitted applications of a round in the given order.
     *
     * @param applicationIds exactly the submitted ones, each once
     */
    @WriteTransaction
    public List<Application> updateOrder(long userId, long roundId, List<Long> applicationIds) {
        long studentId = personService.getStudentId(userId);
        long batchId = roundService.get(roundId).getBatchId();
        personService.getParticipant(batchId, studentId);
        Set<Long> ids = new HashSet<>(applicationIds);
        if (ids.size() != applicationIds.size()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "同一条志愿出现了多次");
        }

        batchGuard.lockShared(batchId);
        getFillingRound(roundId);
        personService.lockParticipant(batchId, studentId).requireStatus(MatchStatus.UNMATCHED);
        Map<Long, Application> submitted = submitted(applicationMapper.selectByStudent(batchId, studentId), roundId)
                .collect(Collectors.toMap(Application::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        if (!submitted.keySet().equals(ids)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "志愿已有变化，请刷新后重新排序");
        }
        List<Long> before = List.copyOf(submitted.keySet());
        List<Application> ordered = applicationIds.stream().map(submitted::get).toList();
        if (before.equals(applicationIds)) {
            return ordered;
        }

        Instant now = clock.instant();
        for (int index = 0; index < ordered.size(); index++) {
            Application application = ordered.get(index);
            application.setPreferenceRank(index + 1);
            application.setUpdatedAt(now);
            update(application, ApplicationStatus.SUBMITTED);
        }
        operationLogService.save(OperationLog.builder().batchId(batchId).roundId(roundId).actorId(userId)
                .action(OperationType.REORDER_APPLICATIONS).entityType(EntityType.ROUND).entityId(roundId)
                .studentId(studentId)
                .before(Map.of("order", before)).after(Map.of("order", applicationIds)).build());
        return ordered;
    }

    /** The record of a withdrawn application for the topic in this round, or null if there is no record. */
    private static Application getWithdrawn(List<Application> all, long roundId, long topicId) {
        Application application = all.stream()
                .filter(other -> other.getRoundId() == roundId && other.getTopicId() == topicId)
                .findFirst().orElse(null);
        if (application != null && application.getStatus() != ApplicationStatus.WITHDRAWN) {
            throw new BusinessException(application.getStatus() == ApplicationStatus.SUBMITTED
                    ? ErrorCode.DUPLICATE_APPLICATION
                    : ErrorCode.INVALID_STATE_TRANSITION);
        }
        return application;
    }

    private static void requireMayApply(TopicPlaces topic, long topicId, List<Application> all, Round round) {
        if (topic.getMajorPlaces() == null) {
            throw new BusinessException(ErrorCode.TOPIC_NOT_ELIGIBLE);
        }
        if (all.stream().anyMatch(other -> other.getTopicId() == topicId && other.rulesOutReapplying())) {
            throw new BusinessException(ErrorCode.REAPPLY_NOT_ALLOWED);
        }
        long active = all.stream().filter(other -> other.getRoundId() == round.getId() && other.isActive()).count();
        if (active >= round.getPreferenceLimit()) {
            throw new BusinessException(ErrorCode.PREFERENCE_LIMIT_REACHED);
        }
    }

    private static void requirePlaces(TopicPlaces topic) {
        if (topic.getTopicPlaces() == 0) {
            throw new BusinessException(ErrorCode.TOPIC_QUOTA_EXHAUSTED);
        }
        if (topic.getMajorPlaces() == 0) {
            throw new BusinessException(ErrorCode.MAJOR_QUOTA_EXHAUSTED);
        }
    }

    private Round getFillingRound(long roundId) {
        Round round = roundService.get(roundId);
        if (!round.isFilling()) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED);
        }
        return round;
    }

    private TopicPlaces getVisibleTopic(long batchId, long topicId, Participant student) {
        TopicPlaces topic = quotaService.getPlaces(batchId, topicId, student.getMajorId());
        if (!topic.isApproved()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return topic;
    }

    private void update(Application application, ApplicationStatus expected) {
        if (applicationMapper.update(application, expected) != 1) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
    }

    /** In the student's order. */
    private static Stream<Application> submitted(List<Application> all, long roundId) {
        return all.stream().filter(application ->
                application.getRoundId() == roundId && application.getStatus() == ApplicationStatus.SUBMITTED);
    }

    private static OperationLog.OperationLogBuilder log(long batchId, Application application) {
        return OperationLog.builder().batchId(batchId).roundId(application.getRoundId())
                .entityType(EntityType.APPLICATION).entityId(application.getId())
                .studentId(application.getStudentId()).topicId(application.getTopicId());
    }
}
