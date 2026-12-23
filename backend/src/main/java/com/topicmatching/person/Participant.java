package com.topicmatching.person;

import java.time.Instant;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import lombok.Getter;
import lombok.Setter;

/** A student on the list of participants of a batch. */
@Getter
@Setter
public class Participant {

    private long batchId;
    private long studentId;
    /** The major when the student was added; quotas and eligibility use it, not the student's present major. */
    private long majorId;
    private MatchStatus matchStatus;
    /** The administrator who excluded the student or took that back; null if the status has come about otherwise. */
    private Long statusChangedBy;
    private Instant joinedAt;
    /** The administrator who added the student. */
    private Long addedBy;

    /** Whether the administrator asks again for what the administrator has already done. */
    boolean hasBeenBroughtTo(MatchStatus status, long actorId) {
        return matchStatus == status && statusChangedBy != null && statusChangedBy == actorId;
    }

    /** Rejects a student who cannot get an admission or apply for one at present. */
    public void requireStatus(MatchStatus expected) {
        ErrorCode error = errorUnless(expected);
        if (error != null) {
            throw new BusinessException(error);
        }
    }

    /** The error of a request that needs the expected status; null if the student has it. */
    public ErrorCode errorUnless(MatchStatus expected) {
        if (matchStatus == expected) {
            return null;
        }
        return switch (matchStatus) {
            case EXCLUDED -> ErrorCode.STUDENT_EXCLUDED_FROM_BATCH;
            case MATCHED -> ErrorCode.STUDENT_ALREADY_ADMITTED;
            default -> ErrorCode.INVALID_STATE_TRANSITION;
        };
    }
}
