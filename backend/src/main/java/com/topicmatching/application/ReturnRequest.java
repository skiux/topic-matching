package com.topicmatching.application;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.Size;

/** @param reason shown to the student */
record ReturnRequest(@Nullable @Size(max = 500) String reason) {
}
