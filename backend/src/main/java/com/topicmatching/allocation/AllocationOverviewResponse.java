package com.topicmatching.allocation;

import java.util.List;

import com.topicmatching.quota.SupplyResponse;

/**
 * What the administrator needs to know before freezing the round, and what has been done so far.
 *
 * @param studentsWithPreferences how many students have submitted at least one preference
 * @param supply                  the free places against the students who are not matched yet
 * @param runs                    the latest first
 */
record AllocationOverviewResponse(int studentsWithPreferences, SupplyResponse supply,
        List<AllocationRunResponse> runs) {
}
