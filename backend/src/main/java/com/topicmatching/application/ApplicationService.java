package com.topicmatching.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.batch.RoundType;
import com.topicmatching.batch.StageService;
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
    private final StageService stageService;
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
        getVisibleTopic(batchId, topicId, personService.getParticipation(batchId, studentId));

        batchGuard.lockShared(batchId);
        Round round = getFillingRound(roundId);
        Participant student = personService.lockParticipant(batchId, studentId);
        student.requireStatus(MatchStatus.UNMATCHED);
        List<Application> all = applicationMapper.selectByStudent(batchId, studentId);
        Application withdrawn = getWithdrawn(all, roundId, topicId);
        TopicPlaces topic = getVisibleTopic(batchId, topicId, student);
        requireMayApply(topic, topicId, all, round);
        applicationLimitService.occupy(roundId, topicId);
        // Read again, because the capacity can have changed while the counter was locked by somebody else
        requirePlaces(getVisibleTopic(batchId, topicId, student));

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
        Application application = getOwn(studentId, applicationId);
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
        changeStatus(application, ApplicationStatus.WITHDRAWN, null);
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
        personService.getParticipation(batchId, studentId);
        applicationIds.forEach(applicationId -> getOwn(studentId, applicationId));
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

    /**
     * The teacher returns an application (APP-5). The student cannot apply for the topic again (BR-17).
     *
     * @param reason shown to the student; null for none
     */
    @WriteTransaction
    public Application returnToStudent(long userId, long applicationId, String reason) {
        Application application = loadForTeacher(userId, applicationId);
        long batchId = roundService.get(application.getRoundId()).getBatchId();

        batchGuard.lockShared(batchId);
        personService.lockParticipant(batchId, application.getStudentId());
        application = load(applicationId);
        if (application.getReasonCode() == ApplicationReason.TEACHER) {
            return application;
        }
        checkDecidable(application);
        if (application.getStatus() != ApplicationStatus.SUBMITTED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }

        applicationLimitService.release(application.getRoundId(), application.getTopicId());
        application.setReasonText(reason);
        changeStatus(application, ApplicationStatus.RETURNED, ApplicationReason.TEACHER);
        operationLogService.save(log(batchId, application).actorId(userId).action(OperationType.RETURN_APPLICATION)
                .before(Map.of("status", ApplicationStatus.SUBMITTED))
                .after(Map.of("status", ApplicationStatus.RETURNED))
                .reasonCode(ApplicationReason.TEACHER.name()).reason(reason).build());
        return application;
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

    @Transactional(readOnly = true)
    public Application get(long applicationId) {
        return load(applicationId);
    }

    /** The application if it is for a topic of the teacher, who never sees preferences for the allocation. */
    @Transactional(readOnly = true)
    public Application getForTeacher(long userId, long applicationId) {
        return loadForTeacher(userId, applicationId);
    }

    /**
     * Refuses a decision of the teacher unless the present stage is the one for the rank of the application and
     * is open (BR-16). Call it while the batch is locked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireDecidable(Application application) {
        checkDecidable(application);
    }

    /**
     * Whether a teacher or the student still has to decide on an application of the student. There are none in
     * closed rounds. Stable while the batch or the student is locked.
     */
    @Transactional(readOnly = true)
    public boolean hasOpenApplications(long batchId, long studentId) {
        return applicationMapper.selectByStudent(batchId, studentId).stream()
                .anyMatch(application -> application.getStatus() == ApplicationStatus.SUBMITTED
                        || application.getStatus() == ApplicationStatus.ADMITTED);
    }

    /**
     * Marks a submitted application as admitted and cancels the student's other submitted ones of the round
     * (APP-4, APP-7). Part of an admission, which holds the lock on the student and logs it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void admit(long batchId, Application application) {
        long roundId = application.getRoundId();
        List<Application> others = submitted(
                applicationMapper.selectByStudent(batchId, application.getStudentId()), roundId)
                .filter(other -> !other.getId().equals(application.getId()))
                .sorted(Comparator.comparingLong(Application::getTopicId)).toList();
        others.forEach(other -> applicationLimitService.release(roundId, other.getTopicId()));

        changeStatus(application, ApplicationStatus.ADMITTED, null);
        others.forEach(other -> endSubmitted(batchId, other, ApplicationStatus.CANCELLED,
                ApplicationReason.STUDENT_ADMITTED));
    }

    /**
     * Cancels the submitted applications for a topic that is withdrawn (APP-8). Part of that change, which holds
     * the exclusive lock on the batch.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelForWithdrawnTopic(long batchId, long topicId) {
        for (Application application : applicationMapper.selectSubmittedByTopic(batchId, topicId)) {
            applicationLimitService.release(application.getRoundId(), topicId);
            endSubmitted(batchId, application, ApplicationStatus.CANCELLED, ApplicationReason.TOPIC_WITHDRAWN);
        }
    }

    /** Cancels what an excluded student has submitted (APP-9). Part of that change, like {@link #admit}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelForExcludedStudent(long batchId, long studentId) {
        List<Application> submitted = applicationMapper.selectByStudent(batchId, studentId).stream()
                .filter(application -> application.getStatus() == ApplicationStatus.SUBMITTED)
                .sorted(Comparator.comparingLong(Application::getTopicId)).toList();
        submitted.forEach(application ->
                applicationLimitService.release(application.getRoundId(), application.getTopicId()));
        submitted.forEach(application -> endSubmitted(batchId, application, ApplicationStatus.CANCELLED,
                ApplicationReason.STUDENT_EXCLUDED));
    }

    /** Whether the teacher has returned the student's application for the topic, or the student declined it (BR-17). */
    @Transactional(readOnly = true)
    public boolean isRuledOut(long batchId, long studentId, long topicId) {
        return applicationMapper.selectByStudent(batchId, studentId).stream()
                .anyMatch(application -> application.getTopicId() == topicId && application.rulesOutReapplying());
    }

    /**
     * Numbers the submitted applications of every student from 1 on, when the filling stage ends (DS-2). Part of
     * that change, which holds the exclusive lock on the batch.
     *
     * @return how many of them get another number
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int updateRanks(long roundId) {
        return applicationMapper.updateRanks(roundId, clock.instant());
    }

    /** How many applications {@link #returnUndecided} would return. */
    @Transactional(readOnly = true)
    public int countUndecided(long roundId, int rank) {
        return applicationMapper.selectSubmittedByRank(roundId, rank).size();
    }

    /**
     * Returns what the teachers have not decided on when a processing stage ends (APP-6). Part of that change, like
     * {@link #updateRanks}.
     *
     * @return how many applications have been returned
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int returnUndecided(long batchId, long roundId, int rank) {
        List<Application> undecided = applicationMapper.selectSubmittedByRank(roundId, rank);
        for (Application application : undecided) {
            applicationLimitService.release(roundId, application.getTopicId());
            endSubmitted(batchId, application, ApplicationStatus.RETURNED, ApplicationReason.PHASE_TIMEOUT);
        }
        return undecided.size();
    }

    /**
     * The student confirms the admission that the application led to (APP-12). Part of that change, like
     * {@link #admit}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirm(long applicationId) {
        changeStatus(getAdmitted(applicationId), ApplicationStatus.CONFIRMED, null);
    }

    /** The pending admission that the application led to has ended (APP-13 to APP-15). Part of that change. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelAdmitted(long applicationId, ApplicationReason reason) {
        Application application = getAdmitted(applicationId);
        applicationLimitService.release(application.getRoundId(), application.getTopicId());
        changeStatus(application, ApplicationStatus.CANCELLED, reason);
    }

    /**
     * The allocation has met this preference of the student (APP-11). Part of its commit, which holds the exclusive
     * lock on the batch and logs the change.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirmPreference(long applicationId) {
        Application application = load(applicationId);
        if (application.getStatus() != ApplicationStatus.SUBMITTED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
        changeStatus(application, ApplicationStatus.CONFIRMED, null);
    }

    /**
     * Cancels the preferences that the allocation has not met (APP-10). Part of its commit.
     *
     * @return how many there were
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelPreferences(long batchId, long roundId) {
        List<Application> unmet = applicationMapper.selectSubmittedByRound(roundId);
        for (Application application : unmet) {
            applicationLimitService.release(roundId, application.getTopicId());
            endSubmitted(batchId, application, ApplicationStatus.CANCELLED, ApplicationReason.ALLOCATION_CLOSED);
        }
        return unmet.size();
    }

    private Application load(long applicationId) {
        Application application = applicationMapper.selectById(applicationId);
        if (application == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return application;
    }

    private Application loadForTeacher(long userId, long applicationId) {
        long teacherId = personService.getTeacherId(userId);
        Application application = load(applicationId);
        if (quotaService.getTeacherId(application.getTopicId()) != teacherId
                || roundService.get(application.getRoundId()).getRoundType() != RoundType.DUAL_SELECTION) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return application;
    }

    private void checkDecidable(Application application) {
        int rank = roundService.get(application.getRoundId()).getStage().processedRank();
        if (rank == 0 || !stageService.isOpen(application.getRoundId())) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED);
        }
        if (application.getPreferenceRank() != rank) {
            throw new BusinessException(ErrorCode.NOT_CURRENT_PREFERENCE_STAGE);
        }
    }

    private Application getOwn(long studentId, long applicationId) {
        Application application = load(applicationId);
        if (application.getStudentId() != studentId) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return application;
    }

    private Application getAdmitted(long applicationId) {
        Application application = load(applicationId);
        if (application.getStatus() != ApplicationStatus.ADMITTED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
        return application;
    }

    private Round getFillingRound(long roundId) {
        Round round = roundService.get(roundId);
        if (!round.isFilling() || !stageService.isOpen(roundId)) {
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

    private void changeStatus(Application application, ApplicationStatus status, ApplicationReason reason) {
        ApplicationStatus before = application.getStatus();
        application.setStatus(status);
        application.setReasonCode(reason);
        application.setUpdatedAt(clock.instant());
        update(application, before);
    }

    /** As a consequence of another change, so the system is the actor. The caller releases the counter. */
    private void endSubmitted(long batchId, Application application, ApplicationStatus status,
            ApplicationReason reason) {
        changeStatus(application, status, reason);
        operationLogService.save(log(batchId, application)
                .action(status == ApplicationStatus.RETURNED
                        ? OperationType.RETURN_APPLICATION
                        : OperationType.CANCEL_APPLICATION)
                .before(Map.of("status", ApplicationStatus.SUBMITTED)).after(Map.of("status", status))
                .reasonCode(reason.name()).build());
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
