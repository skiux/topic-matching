package com.topicmatching.person;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record CorrectMajorRequest(@NotNull Long majorId, @NotBlank @Size(max = 500) String reason) {
}
