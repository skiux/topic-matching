package com.topicmatching.admission;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.application.Application;
import com.topicmatching.application.ApplicationReason;
import com.topicmatching.application.ApplicationService;
import com.topicmatching.application.ApplicationStatus;
import com.topicmatching.batch.BatchGuard;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.batch.Stage;
import com.topicmatching.batch.StageService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.person.MatchStatus;
import com.topicmatching.person.Participant;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.PlaceService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.TopicPlaces;

import lombok.RequiredArgsConstructor;

/**
 * Every admission, whatever its source, is made here (BR-09): one transaction checks the student and the
 * places at all three levels, changes the states and counters and writes the business log.
 */
@Service
@RequiredArgsConstructor
public class AdmissionService {

    private final AdmissionMapper admissionMapper;
    private final BatchGuard batchGuard;
    private final RoundService roundService;
    private final StageService stageService;
    private final PersonService personService;
    private final QuotaService quotaService;
    private final PlaceService placeService;
    private final ApplicationService applicationService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    /** A teacher admits a student who applied for one of the teacher's topics (APP-4). The student has to confirm. */
    @WriteTransaction
    public Admission admit(long userId, long applicationId) {
        Application application = applicationService.getForTeacher(userId, applicationId);
        long batchId = roundService.get(application.getRoundId()).getBatchId();

        batchGuard.lockShared(batchId);
        Participant student = personService.lockParticipant(batchId, application.getStudentId());
        application = applicationService.get(applicationId);
        if (application.getStatus() == ApplicationStatus.ADMITTED) {
            return admissionMapper.selectPendingByApplication(applicationId);
        }
        applicationService.requireDecidable(application);
        student.requireStatus(MatchStatus.UNMATCHED);
        if (application.getStatus() != ApplicationStatus.SUBMITTED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }

        long teacherId = personService.getTeacherId(userId);
        placeService.occupy(batchId, teacherId, application.getTopicId(), student.getMajorId());
        applicationService.admit(batchId, application);
        Admission admission = insert(student, teacherId, application.getTopicId(), AdmissionSource.DUAL_SELECTION,
                AdmissionStatus.PENDING, application.getRoundId(), applicationId);
        operationLogService.save(log(admission).actorId(userId).action(OperationType.ADMIT)
                .before(Map.of("application", ApplicationStatus.SUBMITTED, "student", MatchStatus.UNMATCHED))
                .after(Map.of("status", AdmissionStatus.PENDING, "application", ApplicationStatus.ADMITTED,
                        "student", MatchStatus.MATCHED))
                .build());
        return admission;
    }

    /** The student accepts a pending admission (APP-12, ADM-6). The places have been taken before. */
    @WriteTransaction
    public Admission confirm(long userId, long admissionId) {
        lock(getOwn(userId, admissionId));
        Admission admission = admissionMapper.selectById(admissionId);
        if (admission.hasBeenDecidedBy(userId, AdmissionStatus.EFFECTIVE)) {
            return admission;
        }
        requireConfirmable(admission);

        applicationService.confirm(admission.getApplicationId());
        decide(admission, AdmissionStatus.EFFECTIVE, userId);
        operationLogService.save(log(admission).actorId(userId).action(OperationType.CONFIRM_ADMISSION)
                .before(Map.of("status", AdmissionStatus.PENDING, "application", ApplicationStatus.ADMITTED))
                .after(Map.of("status", AdmissionStatus.EFFECTIVE, "application", ApplicationStatus.CONFIRMED))
                .build());
        return admission;
    }

    /** The student turns a pending admission down (APP-13, ADM-7). */
    @WriteTransaction
    public Admission decline(long userId, long admissionId) {
        Participant student = lock(getOwn(userId, admissionId));
        Admission admission = admissionMapper.selectById(admissionId);
        if (admission.hasBeenDecidedBy(userId, AdmissionStatus.CANCELLED)) {
            return admission;
        }
        requireConfirmable(admission);

        end(admission, student, AdmissionStatus.CANCELLED, userId, OperationType.DECLINE_ADMISSION,
                ApplicationReason.STUDENT_DECLINED, null);
        return admission;
    }

    /** The administrator ends a pending or effective admission (ADM-8, ADM-9). */
    @WriteTransaction
    public Admission revoke(long userId, long admissionId, String reason) {
        Participant student = lock(get(admissionId));
        Admission admission = admissionMapper.selectById(admissionId);
        if (admission.hasBeenDecidedBy(userId, AdmissionStatus.REVOKED)) {
            return admission;
        }
        roundService.requireNotFrozen(admission.getBatchId());
        if (admission.getStatus() != AdmissionStatus.EFFECTIVE) {
            requirePending(admission);
        }

        end(admission, student, AdmissionStatus.REVOKED, userId, OperationType.REVOKE_ADMISSION,
                ApplicationReason.ADMIN_REVOKED, reason);
        return admission;
    }

    /** How many admissions {@link #cancelUnconfirmed} would cancel. */
    @Transactional(readOnly = true)
    public int countUnconfirmed(long roundId) {
        return admissionMapper.selectPendingByRound(roundId).size();
    }

    /**
     * Ends the admissions that the students have not answered when the round is settled (APP-14, ADM-7). Part of
     * that change, which holds the exclusive lock on the batch.
     *
     * @return how many there were
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelUnconfirmed(long roundId) {
        List<Admission> unconfirmed = admissionMapper.selectPendingByRound(roundId);
        for (Admission admission : unconfirmed) {
            Participant student = personService.lockParticipant(admission.getBatchId(), admission.getStudentId());
            end(admission, student, AdmissionStatus.CANCELLED, null, OperationType.CANCEL_ADMISSION,
                    ApplicationReason.CONFIRM_TIMEOUT, null);
        }
        return unconfirmed.size();
    }

    /**
     * The allocation gives a student a topic (ADM-2, ADM-3); it is effective at once. Part of the commit of the
     * plan, which holds the exclusive lock on the batch.
     *
     * @param preferenceId the application that is met; null for a topic that has been drawn
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Admission allocate(long batchId, long roundId, long studentId, long teacherId, long topicId,
            Long preferenceId) {
        Participant student = personService.lockParticipant(batchId, studentId);
        student.requireStatus(MatchStatus.ALLOCATING);

        placeService.occupy(batchId, teacherId, topicId, student.getMajorId());
        boolean drawn = preferenceId == null;
        if (!drawn) {
            applicationService.confirmPreference(preferenceId);
        }
        Admission admission = insert(student, teacherId, topicId,
                drawn ? AdmissionSource.ALLOCATION_RANDOM : AdmissionSource.ALLOCATION_PREFERENCE,
                AdmissionStatus.EFFECTIVE, roundId, preferenceId);
        operationLogService.save(log(admission).action(OperationType.ALLOCATE)
                .before(drawn ? Map.of("student", MatchStatus.ALLOCATING)
                        : Map.of("student", MatchStatus.ALLOCATING, "application", ApplicationStatus.SUBMITTED))
                .after(state(AdmissionStatus.EFFECTIVE, MatchStatus.MATCHED,
                        drawn ? null : ApplicationStatus.CONFIRMED))
                .build());
        return admission;
    }

    /**
     * The administrator gives a topic to a student who is left over after the allocation (ADM-4), or in advance
     * before the first round (ADM-5). The admission is effective at once.
     *
     * @param exclusionConfirmed whether the administrator goes on although the teacher has returned the student's
     *                           application for the topic, or the student has declined it (BR-17)
     */
    @WriteTransaction
    public Admission assign(long userId, long batchId, long studentId, long topicId, String reason,
            boolean exclusionConfirmed) {
        // Before the lock, because a missing student or topic is reported before a closed batch
        long majorId = personService.getParticipant(batchId, studentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)).getMajorId();
        quotaService.getPlaces(batchId, topicId, majorId);

        batchGuard.lockShared(batchId);
        roundService.requireNotFrozen(batchId);
        boolean inAdvance = stageService.getTopicReview(batchId).isPresent();
        if (!inAdvance && !roundService.isAllocationClosed(batchId)) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED, "只能在第一轮填报开始前，或调剂结束后指派");
        }
        Participant student = personService.lockParticipant(batchId, studentId);
        MatchStatus before = inAdvance ? MatchStatus.UNMATCHED : MatchStatus.MANUAL;
        student.requireStatus(before);
        TopicPlaces topic = getApproved(batchId, topicId, student);
        if (topic.getMajorPlaces() == null) {
            throw new BusinessException(ErrorCode.TOPIC_NOT_ELIGIBLE);
        }

        placeService.occupy(batchId, topic.getTeacherId(), topicId, student.getMajorId());
        // Read again, because before the first round the teacher can have changed the topic until it was locked
        getApproved(batchId, topicId, student);
        boolean excluded = applicationService.isRuledOut(batchId, studentId, topicId);
        if (excluded && !exclusionConfirmed) {
            throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "确认并在原因中说明后可以继续",
                    List.of(new ErrorItem(null, "教师退回过该生对这道题目的志愿，或该生拒绝过这道题目的录取")));
        }
        Admission admission = insert(student, topic.getTeacherId(), topicId,
                inAdvance ? AdmissionSource.PRE_ASSIGNED : AdmissionSource.MANUAL, AdmissionStatus.EFFECTIVE, null,
                null);
        Map<String, Object> after = new HashMap<>(state(AdmissionStatus.EFFECTIVE, MatchStatus.MATCHED, null));
        if (excluded) {
            after.put("exclusionConfirmed", true);
        }
        operationLogService.save(log(admission).actorId(userId).action(OperationType.ASSIGN_MANUALLY)
                .before(Map.of("student", before)).after(after).reason(reason).build());
        return admission;
    }

    private TopicPlaces getApproved(long batchId, long topicId, Participant student) {
        TopicPlaces topic = quotaService.getPlaces(batchId, topicId, student.getMajorId());
        if (!topic.isApproved()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "题目未通过审核或已撤下");
        }
        return topic;
    }

    /**
     * The places have been taken before.
     *
     * @param roundId       the round that has led to the admission; null if none has
     * @param applicationId the application that has; null if there is none
     */
    private Admission insert(Participant student, long teacherId, long topicId, AdmissionSource source,
            AdmissionStatus status, Long roundId, Long applicationId) {
        Admission admission = new Admission();
        admission.setApplicationId(applicationId);
        admission.setRoundId(roundId);
        admission.setBatchId(student.getBatchId());
        admission.setStudentId(student.getStudentId());
        admission.setMajorId(student.getMajorId());
        admission.setTeacherId(teacherId);
        admission.setTopicId(topicId);
        admission.setSource(source);
        admission.setStatus(status);
        admission.setCreatedAt(clock.instant());
        admissionMapper.insert(admission);
        personService.updateMatchStatus(student, MatchStatus.MATCHED);
        return admission;
    }

    /**
     * Gives the places back; an application that is still waiting for the student's answer is cancelled.
     *
     * @param userId null for the system
     */
    private void end(Admission admission, Participant student, AdmissionStatus status, Long userId,
            OperationType action, ApplicationReason reasonCode, String reason) {
        AdmissionStatus before = admission.getStatus();
        boolean pending = before == AdmissionStatus.PENDING;
        placeService.release(admission.getBatchId(), admission.getTeacherId(), admission.getTopicId(),
                admission.getMajorId());
        if (pending) {
            applicationService.cancelAdmitted(admission.getApplicationId(), reasonCode);
        }
        decide(admission, status, userId);
        MatchStatus matchStatus = roundService.isAllocationClosed(admission.getBatchId())
                ? MatchStatus.MANUAL
                : MatchStatus.UNMATCHED;
        personService.updateMatchStatus(student, matchStatus);
        operationLogService.save(log(admission).actorId(userId).action(action)
                .before(state(before, MatchStatus.MATCHED, pending ? ApplicationStatus.ADMITTED : null))
                .after(state(status, matchStatus, pending ? ApplicationStatus.CANCELLED : null))
                .reasonCode(reasonCode.name()).reason(reason).build());
    }

    private void decide(Admission admission, AdmissionStatus status, Long userId) {
        AdmissionStatus before = admission.getStatus();
        admission.setStatus(status);
        admission.setDecidedAt(clock.instant());
        admission.setDecidedBy(userId);
        if (admissionMapper.updateDecision(admission, before) != 1) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
    }

    private Admission get(long admissionId) {
        Admission admission = admissionMapper.selectById(admissionId);
        if (admission == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return admission;
    }

    private Admission getOwn(long userId, long admissionId) {
        Admission admission = get(admissionId);
        if (admission.getStudentId() != personService.getStudentId(userId)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return admission;
    }

    private Participant lock(Admission admission) {
        batchGuard.lockShared(admission.getBatchId());
        return personService.lockParticipant(admission.getBatchId(), admission.getStudentId());
    }

    /** The student answers in the confirmation stage of the round; the settlement ends what is left (BR-03). */
    private void requireConfirmable(Admission admission) {
        if (admission.getSource() == AdmissionSource.DUAL_SELECTION) {
            Round round = roundService.get(admission.getRoundId());
            if (!round.hasBegun(Stage.CONFIRMING)) {
                throw new BusinessException(ErrorCode.STAGE_CLOSED, "确认阶段还没有开始");
            }
            if (!stageService.isOpen(round.getId())) {
                throw new BusinessException(ErrorCode.CONFIRM_EXPIRED);
            }
        }
        requirePending(admission);
    }

    private static void requirePending(Admission admission) {
        if (admission.getStatus() != AdmissionStatus.PENDING) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }
    }

    /** For the business log; the application only if it changes too. */
    private static Map<String, Object> state(AdmissionStatus status, MatchStatus student,
            ApplicationStatus application) {
        return application == null
                ? Map.of("status", status, "student", student)
                : Map.of("status", status, "student", student, "application", application);
    }

    private static OperationLog.OperationLogBuilder log(Admission admission) {
        return OperationLog.builder().batchId(admission.getBatchId()).roundId(admission.getRoundId())
                .entityType(EntityType.ADMISSION).entityId(admission.getId())
                .studentId(admission.getStudentId()).topicId(admission.getTopicId());
    }
}
