package com.topicmatching.application;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * @param round        null before the first round starts
 * @param applications the latest round first, each round in the student's order
 */
record StudentApplicationsResponse(@Nullable CurrentRoundResponse round,
        List<StudentApplicationResponse> applications) {
}
