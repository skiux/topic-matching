package com.topicmatching.admission;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** @param decidedAt when it was confirmed or ended */
record AdmissionResponse(long id, long topicId, @Nullable Long applicationId, AdmissionSource source,
        AdmissionStatus status, Instant createdAt, @Nullable Instant decidedAt) {

    static AdmissionResponse of(Admission admission) {
        return new AdmissionResponse(admission.getId(), admission.getTopicId(), admission.getApplicationId(),
                admission.getSource(), admission.getStatus(), admission.getCreatedAt(), admission.getDecidedAt());
    }
}
