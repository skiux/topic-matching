package com.topicmatching.person;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record AddParticipantRequest(@NotBlank @Size(max = 50) String studentNo, @NotBlank @Size(max = 500) String reason) {
}
