package com.topicmatching.person;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.Size;

/** The complete profile; what is null is left empty. */
record UpdateTeacherProfileRequest(@Nullable @Size(max = 50) String title,
        @Nullable @Size(max = 500) String researchArea, @Nullable @Size(max = 200) String contact) {
}
