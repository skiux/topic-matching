package com.topicmatching.person;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/** Students, teachers and the participants of the batches. */
@Service
@RequiredArgsConstructor
public class PersonService {

    private final PersonMapper personMapper;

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
        personMapper.updateMatchStatus(participant);
    }

    private static long present(Long personId) {
        if (personId == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return personId;
    }
}
