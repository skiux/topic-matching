package com.topicmatching.publication;

import org.jspecify.annotations.Nullable;

import com.topicmatching.admission.PublishedSource;

/**
 * The only data of an admission that others may see (decision 0015, item 3).
 *
 * @param majorName the major with which the student was admitted
 * @param roundNo   the round of a dual selection
 */
record PublishedAdmissionResponse(String studentNo, String studentName, String majorName, String className,
        String topicTitle, String teacherName, PublishedSource source, @Nullable Integer roundNo) {
}
