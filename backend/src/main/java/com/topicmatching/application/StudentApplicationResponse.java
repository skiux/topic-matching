package com.topicmatching.application;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * An application as the student sees it.
 *
 * @param reasonText the teacher's words when returning it
 */
record StudentApplicationResponse(long id, int roundNo, long topicId, String topicTitle, String teacherName,
        int preferenceRank, ApplicationStatus status, @Nullable ApplicationReason reasonCode,
        @Nullable String reasonText, @Nullable String applyReason, Instant submittedAt) {
}
