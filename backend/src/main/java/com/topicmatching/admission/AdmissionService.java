package com.topicmatching.admission;

import java.time.Clock;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.topicmatching.application.Application;
import com.topicmatching.application.ApplicationService;
import com.topicmatching.application.ApplicationStatus;
import com.topicmatching.batch.BatchGuard;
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
import com.topicmatching.quota.PlaceService;
import com.topicmatching.quota.QuotaService;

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
    private final PersonService personService;
    private final QuotaService quotaService;
    private final PlaceService placeService;
    private final ApplicationService applicationService;
    private final OperationLogService operationLogService;
    private final Clock clock;

    /** A teacher admits a student who applied for one of the teacher's topics (APP-4). The student has to confirm. */
    @WriteTransaction
    public Admission admit(long userId, long applicationId) {
        Application application = applicationService.get(applicationId);
        long topicId = application.getTopicId();
        long teacherId = quotaService.getTeacherId(topicId);
        if (teacherId != personService.getTeacherId(userId)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        long batchId = roundService.get(application.getRoundId()).getBatchId();

        batchGuard.lockShared(batchId);
        Participant student = personService.lockParticipant(batchId, application.getStudentId());
        application = applicationService.get(applicationId);
        if (application.getStatus() == ApplicationStatus.ADMITTED) {
            return admissionMapper.selectPendingByApplication(applicationId);
        }
        student.requireStatus(MatchStatus.UNMATCHED);
        if (application.getStatus() != ApplicationStatus.SUBMITTED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
        }

        placeService.occupy(batchId, teacherId, topicId, student.getMajorId());
        applicationService.admit(batchId, application);
        Admission admission = newAdmission(student, teacherId, topicId);
        admission.setSource(AdmissionSource.DUAL_SELECTION);
        admission.setStatus(AdmissionStatus.PENDING);
        admission.setApplicationId(applicationId);
        admission.setRoundId(application.getRoundId());
        admissionMapper.insert(admission);
        personService.updateMatchStatus(student, MatchStatus.MATCHED);
        operationLogService.save(log(admission).actorId(userId).action(OperationType.ADMIT)
                .before(Map.of("application", ApplicationStatus.SUBMITTED, "student", MatchStatus.UNMATCHED))
                .after(Map.of("status", AdmissionStatus.PENDING, "application", ApplicationStatus.ADMITTED,
                        "student", MatchStatus.MATCHED))
                .build());
        return admission;
    }

    private Admission newAdmission(Participant student, long teacherId, long topicId) {
        Admission admission = new Admission();
        admission.setBatchId(student.getBatchId());
        admission.setStudentId(student.getStudentId());
        admission.setMajorId(student.getMajorId());
        admission.setTeacherId(teacherId);
        admission.setTopicId(topicId);
        admission.setCreatedAt(clock.instant());
        return admission;
    }

    private static OperationLog.OperationLogBuilder log(Admission admission) {
        return OperationLog.builder().batchId(admission.getBatchId()).roundId(admission.getRoundId())
                .entityType(EntityType.ADMISSION).entityId(admission.getId())
                .studentId(admission.getStudentId()).topicId(admission.getTopicId());
    }
}
