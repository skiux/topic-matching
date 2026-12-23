package com.topicmatching.quota;

import org.jspecify.annotations.Nullable;

/**
 * @param capacity      null if the teacher has no quota in the batch yet
 * @param topicCapacity the capacities of the teacher's topics that are pending review or approved together
 */
record TeacherQuotaResponse(long teacherId, String teacherNo, String name, @Nullable Integer capacity, int occupied,
        long topicCapacity) {
}
