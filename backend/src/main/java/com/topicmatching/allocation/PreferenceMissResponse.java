package com.topicmatching.allocation;

import java.util.Arrays;
import java.util.List;

import com.topicmatching.allocation.algorithm.AllocationDetail.MissReason;

/** Why a preference of the student could not be met when it was the student's turn. */
record PreferenceMissResponse(int preferenceRank, MissReason reason) {

    /** @param misses such as {@code 1:TOPIC_FULL,2:MAJOR_QUOTA_FULL}; empty for none */
    static List<PreferenceMissResponse> parse(String misses) {
        return Arrays.stream(misses.split(",")).filter(miss -> !miss.isEmpty()).map(miss -> {
            String[] parts = miss.split(":");
            return new PreferenceMissResponse(Integer.parseInt(parts[0]), MissReason.valueOf(parts[1]));
        }).toList();
    }
}
