package com.topicmatching.application;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

record ApplicationResponse(long id, long roundId, long topicId, int preferenceRank, ApplicationStatus status,
        @Nullable String applyReason, Instant submittedAt) {

    static ApplicationResponse of(Application application) {
        return new ApplicationResponse(application.getId(), application.getRoundId(), application.getTopicId(),
                application.getPreferenceRank(), application.getStatus(), application.getApplyReason(),
                application.getSubmittedAt());
    }
}
