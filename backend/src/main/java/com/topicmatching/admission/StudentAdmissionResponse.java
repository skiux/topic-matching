package com.topicmatching.admission;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.topicmatching.common.error.ErrorCode;

/**
 * An admission as the student sees it.
 *
 * @param roundNo           the round that it comes from; null for a manual assignment
 * @param decidedAt         when it was confirmed or ended
 * @param confirmStartAt    the planned confirmation stage; null if the student does not have to answer any more
 * @param unavailableReason the error that an answer would get at present; null if the student can confirm or decline
 */
record StudentAdmissionResponse(long id, long topicId, String topicTitle, String teacherName,
        @Nullable String teacherContact, AdmissionSource source, @Nullable Integer roundNo, AdmissionStatus status,
        Instant createdAt, @Nullable Instant decidedAt, @Nullable Instant confirmStartAt,
        @Nullable Instant confirmEndAt, @Nullable ErrorCode unavailableReason) {
}
