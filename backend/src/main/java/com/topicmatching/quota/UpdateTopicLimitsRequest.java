package com.topicmatching.quota;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

record UpdateTopicLimitsRequest(@NotEmpty List<@NotNull @Valid TopicLimit> limits) {
}
