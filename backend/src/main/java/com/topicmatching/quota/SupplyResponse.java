package com.topicmatching.quota;

import java.util.List;

/**
 * The free places of a batch against the participants who need one. Too few in total keep the first round from
 * beginning; otherwise the administrator has to confirm that there are too few in total or for a major.
 */
public record SupplyResponse(long freePlaces, long unmatched, List<MajorPlacesResponse> majors) {

    public record MajorPlacesResponse(long majorId, String majorName, long freePlaces, long unmatched) {
    }

    public static SupplyResponse of(Supply supply) {
        return new SupplyResponse(supply.freePlaces(), supply.unmatched(),
                supply.majors().stream().map(major -> new MajorPlacesResponse(major.majorId(), major.majorName(),
                        major.freePlaces(), major.unmatched())).toList());
    }
}
