package com.topicmatching.person;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;

import lombok.RequiredArgsConstructor;

/** Students, teachers and the participants of the batches. */
@Service
@RequiredArgsConstructor
public class PersonService {

    private final PersonMapper personMapper;
    private final MajorService majorService;
    private final OperationLogService operationLogService;

    /** The student behind an account. */
    @Transactional(readOnly = true)
    public long getStudentId(long userId) {
        return present(personMapper.selectStudentId(userId));
    }

    /** The teacher behind an account. */
    @Transactional(readOnly = true)
    public long getTeacherId(long userId) {
        return present(personMapper.selectTeacherId(userId));
    }

    /** The name of the student or teacher behind an account; null for administrators. */
    @Transactional(readOnly = true)
    public String getName(long userId) {
        return personMapper.selectName(userId);
    }

    /** The majors of the participants of the batch. */
    @Transactional(readOnly = true)
    public List<Major> listMajors(long batchId) {
        return personMapper.selectParticipantMajors(batchId);
    }

    /** @param majorIds at least one */
    @Transactional(readOnly = true)
    public boolean areMajors(Set<Long> majorIds) {
        return personMapper.countMajors(majorIds) == majorIds.size();
    }

    /** Those of the students with these numbers who are in the system; ignores case like the unique key. */
    @Transactional(readOnly = true)
    public List<Student> listStudents(Collection<String> numbers) {
        return personMapper.selectStudentsByNumber(numbers);
    }

    /** Corrects the major of the person. Batches keep the one they have saved (decision 0014, item 5). */
    @WriteTransaction
    public Student updateMajor(long studentId, long majorId, String reason, long actorId) {
        Student student = personMapper.selectStudentForUpdate(studentId);
        if (student == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        majorService.get(majorId);
        long before = student.getMajorId();
        if (before != majorId) {
            student.setMajorId(majorId);
            personMapper.updateStudentMajor(student);
            operationLogService.save(OperationLog.builder().actorId(actorId)
                    .action(OperationType.CORRECT_STUDENT_MAJOR)
                    .entityType(EntityType.STUDENT).entityId(studentId).studentId(studentId)
                    .before(Map.of("majorId", before)).after(Map.of("majorId", majorId)).reason(reason).build());
        }
        return student;
    }

    @Transactional(readOnly = true)
    public Optional<Participant> getParticipant(long batchId, long studentId) {
        return Optional.ofNullable(personMapper.selectParticipant(batchId, studentId));
    }

    /** The participant behind a request of the student, who may only see the own batches. */
    @Transactional(readOnly = true)
    public Participant getParticipation(long batchId, long studentId) {
        Participant participant = personMapper.selectParticipant(batchId, studentId);
        if (participant == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "不在本批次的参与名单中");
        }
        return participant;
    }

    /** Whatever their match status is. */
    @Transactional(readOnly = true)
    public int countParticipants(long batchId) {
        return personMapper.countParticipants(batchId);
    }

    /** Whether there are participants without an admission who still take part. */
    @Transactional(readOnly = true)
    public boolean hasUnmatched(long batchId) {
        return personMapper.selectUnmatchedExists(batchId);
    }

    /** Whether there are participants who have neither an admission nor been excluded. */
    @Transactional(readOnly = true)
    public boolean hasUnsettled(long batchId) {
        return personMapper.selectUnsettledExists(batchId);
    }

    /**
     * Locks the row that guards the student's applications, admission and match status. Everything that
     * changes them holds this lock or the exclusive lock on the batch.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Participant lockParticipant(long batchId, long studentId) {
        Participant participant = personMapper.selectParticipantForUpdate(batchId, studentId);
        if (participant == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "学生不在本批次的参与名单中");
        }
        return participant;
    }

    /** Call it with a locked participant only. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateMatchStatus(Participant participant, MatchStatus matchStatus) {
        participant.setMatchStatus(matchStatus);
        participant.setStatusChangedBy(null);
        personMapper.updateMatchStatus(participant);
    }

    /**
     * Changes the status of all participants who have the first one. Part of a change of the allocation, which holds
     * the exclusive lock on the batch.
     *
     * @return how many there were
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int updateMatchStatuses(long batchId, MatchStatus from, MatchStatus to) {
        return personMapper.updateMatchStatuses(batchId, from, to);
    }

    private static long present(Long personId) {
        if (personId == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return personId;
    }
}
