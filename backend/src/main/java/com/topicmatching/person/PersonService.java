package com.topicmatching.person;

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

    /** For a request of the student, who may only take part in batches with the student on the list. */
    @Transactional(readOnly = true)
    public Participant getParticipant(long batchId, long studentId) {
        return present(personMapper.selectParticipant(batchId, studentId));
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

    /** The user asks for something that belongs to others if the user is not the person or not on the list. */
    private static <T> T present(T value) {
        if (value == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return value;
    }
}
