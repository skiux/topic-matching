package com.topicmatching.quota;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The quota that a teacher is to have in a batch. */
public record TeacherCapacity(@NotNull Long teacherId, @NotNull @Min(0) Integer capacity) {
}
