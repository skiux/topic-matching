package com.topicmatching.batch;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.quota.Supply;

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

    /**
     * If the free places are fewer than the unmatched participants in total, the first round cannot begin. In
     * later rounds, and for a single major in every round, the administrator has to confirm it.
     */
    record SupplyResponse(long freePlaces, long unmatched, List<MajorPlacesResponse> majors) {

        static SupplyResponse of(Supply supply) {
            return new SupplyResponse(supply.freePlaces(), supply.unmatched(),
                    supply.majors().stream().map(major -> new MajorPlacesResponse(major.majorId(),
                            major.majorName(), major.freePlaces(), major.unmatched())).toList());
        }
    }

    record MajorPlacesResponse(long majorId, String majorName, long freePlaces, long unmatched) {
    }
}
