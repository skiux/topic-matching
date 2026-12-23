package com.topicmatching.person;

import org.jspecify.annotations.Nullable;

/**
 * What teachers see of a student who applies for one of their topics.
 *
 * @param majorName the present major; a batch keeps the one with which the student has joined
 * @param profile   introduction and skills, the only part that the student maintains
 */
record StudentProfileResponse(String studentNo, String name, String majorName, String className,
        @Nullable String profile) {
}
