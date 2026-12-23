package com.topicmatching.application;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * An application as the teacher sees it.
 *
 * @param reasonText     what the teacher wrote when returning it
 * @param majorName      the major that counts for the batch
 * @param studentProfile the student's introduction and skills
 * @param decidable      whether it belongs to the present stage and has not been decided on
 */
record TeacherApplicationResponse(long id, int roundNo, long topicId, String topicTitle, int preferenceRank,
        ApplicationStatus status, @Nullable ApplicationReason reasonCode, @Nullable String reasonText,
        @Nullable String applyReason, Instant submittedAt, String studentNo, String studentName, String majorName,
        String className, @Nullable String studentProfile, boolean decidable) {
}
