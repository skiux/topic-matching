package com.topicmatching.batch;

import org.jspecify.annotations.Nullable;

import com.topicmatching.quota.SupplyResponse;

/**
 * What happens when the administrator goes on to the next stage.
 *
 * @param topicsToWithdraw     the topics that are not approved when the first round begins
 * @param applicationsToReturn the applications of the processing stage that no teacher has decided on
 * @param admissionsToCancel   the admissions that the students have not confirmed when the round is closed
 * @param supply               the free places when a round begins; null for the other stages
 */
record AdvancePreviewResponse(StageRef currentStage, StageRef nextStage, int topicsToWithdraw,
        int applicationsToReturn, int admissionsToCancel, @Nullable SupplyResponse supply) {
}
