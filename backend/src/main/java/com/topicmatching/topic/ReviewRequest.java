package com.topicmatching.topic;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param comment shown to the teacher and, once the topic is published, to the students */
record ReviewRequest(@NotNull ReviewDecision decision, @Nullable @Size(max = 500) String comment) {
}
