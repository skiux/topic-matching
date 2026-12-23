package com.topicmatching.quota;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** How many applications a topic may have in a round. */
public record TopicLimit(@NotNull Long topicId, @NotNull @Min(1) Integer applicationLimit) {
}
