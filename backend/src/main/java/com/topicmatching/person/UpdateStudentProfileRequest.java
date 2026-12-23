package com.topicmatching.person;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.Size;

/** @param profile introduction and skills; null for none */
record UpdateStudentProfileRequest(@Nullable @Size(max = 2000) String profile) {
}
