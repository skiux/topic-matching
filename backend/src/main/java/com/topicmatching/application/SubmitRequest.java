package com.topicmatching.application;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record SubmitRequest(@NotNull Long roundId, @NotNull Long topicId, @Size(max = 500) String applyReason) {
}
