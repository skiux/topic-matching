package com.topicmatching.admission;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * An admission to a topic of the teacher.
 *
 * @param majorName the major with which the student was admitted
 * @param roundNo   the round that it comes from; null for a manual assignment
 * @param status    PENDING until the student confirms, then EFFECTIVE
 */
record TeacherAdmissionResponse(long id, long topicId, String topicTitle, String studentNo, String studentName,
        String majorName, String className, PublishedSource source, @Nullable Integer roundNo, AdmissionStatus status,
        Instant createdAt) {
}
