package com.topicmatching.admission;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * A pending or effective admission.
 *
 * @param majorName the major with which the student was admitted
 * @param roundNo   the round that it comes from; null for a manual assignment
 */
record AdminAdmissionResponse(long id, long studentId, String studentNo, String studentName, String className,
        String majorName, long topicId, String topicTitle, String teacherName, AdmissionSource source,
        @Nullable Integer roundNo, AdmissionStatus status, Instant createdAt) {
}
