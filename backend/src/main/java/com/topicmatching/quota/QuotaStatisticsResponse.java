package com.topicmatching.quota;

import java.util.List;

/**
 * @param topicCapacity the capacities of the approved topics together
 * @param freePlaces    the free places of the approved topics together
 * @param unmatched     the participants without an admission
 */
record QuotaStatisticsResponse(long teacherCapacity, long teacherOccupied, long topicCapacity, long topicOccupied,
        long freePlaces, long unmatched, List<MajorSupplyResponse> majors) {

    /**
     * @param quota      the sum of the effective quotas in the approved topics
     * @param freePlaces the sum over the topics of the smaller of the topic's and the major's free places
     */
    record MajorSupplyResponse(long majorId, String majorName, long quota, long occupied, long freePlaces,
            long unmatched) {

        static MajorSupplyResponse of(MajorSupply major) {
            return new MajorSupplyResponse(major.majorId(), major.majorName(), major.quota(), major.occupied(),
                    major.freePlaces(), major.unmatched());
        }
    }

    static QuotaStatisticsResponse of(QuotaTotals totals, Supply supply) {
        return new QuotaStatisticsResponse(totals.teacherCapacity(), totals.teacherOccupied(),
                totals.topicCapacity(), totals.topicOccupied(), supply.freePlaces(), supply.unmatched(),
                supply.majors().stream().map(MajorSupplyResponse::of).toList());
    }
}
