package com.topicmatching.person;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/** Students and their participation in batches. */
@Service
@RequiredArgsConstructor
public class PersonService {

    private final PersonMapper personMapper;

    /** The student behind an account. */
    @Transactional(readOnly = true)
    public long getStudentId(long userId) {
        Long studentId = personMapper.selectStudentId(userId);
        if (studentId == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return studentId;
    }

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
        return present(personMapper.selectParticipantForUpdate(batchId, studentId));
    }

    private static Participant present(Participant participant) {
        if (participant == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "不在本批次的参与名单中");
        }
        return participant;
    }
}
