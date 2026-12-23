package com.topicmatching.person;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record SaveMajorRequest(@NotBlank @Size(max = 100) String name) {
}
