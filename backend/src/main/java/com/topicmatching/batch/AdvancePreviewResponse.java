package com.topicmatching.batch;

import java.util.List;

import com.topicmatching.quota.Supply;

/**
 * What happens when the first round begins.
 *
 * @param topicsToWithdraw the topics that are not approved
 * @param freePlaces       the free places of the approved topics; the round can only begin if they are enough
 * @param unmatched        the participants without an admission
 */
record AdvancePreviewResponse(StageRef currentStage, StageRef nextStage, int topicsToWithdraw, long freePlaces,
        long unmatched, List<MajorPlacesResponse> majors) {

    /** If a major has fewer free places than unmatched participants, the administrator has to confirm it. */
    record MajorPlacesResponse(long majorId, String majorName, long freePlaces, long unmatched) {
    }

    static AdvancePreviewResponse of(StageRef currentStage, StageRef nextStage, int topicsToWithdraw,
            Supply supply) {
        return new AdvancePreviewResponse(currentStage, nextStage, topicsToWithdraw, supply.freePlaces(),
                supply.unmatched(), supply.majors().stream().map(major -> new MajorPlacesResponse(
                        major.majorId(), major.majorName(), major.freePlaces(), major.unmatched())).toList());
    }
}
