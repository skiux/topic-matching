package com.topicmatching.person;

import org.jspecify.annotations.Nullable;

/** What students see of a teacher with the topics; the number and the name can only be changed by an import. */
record TeacherProfileResponse(String teacherNo, String name, @Nullable String title, @Nullable String researchArea,
        @Nullable String contact) {
}
