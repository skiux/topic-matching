package com.topicmatching.quota;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The calculated major quotas of a topic (BR-08). A quota limits how many students of one major the
 * topic takes; it is not a share, so the quotas of a topic may add up to more than its capacity.
 */
public final class MajorQuotas {

    private MajorQuotas() {
    }

    /**
     * Calculates ceil(n × capacity / N) for every eligible major, where n is the number of
     * participants of the major and N that of all eligible majors together. The result is at most the
     * capacity because n is at most N. Without any participants every quota is 0.
     *
     * @param participants the participants of the batch by major id; a missing major has none
     * @return the quota of every eligible major by major id
     */
    public static Map<Long, Integer> calculate(int capacity, Set<Long> eligibleMajors,
            Map<Long, Integer> participants) {
        long total = eligibleMajors.stream().mapToLong(major -> participants.getOrDefault(major, 0)).sum();
        Map<Long, Integer> quotas = new TreeMap<>();
        for (Long major : eligibleMajors) {
            long count = participants.getOrDefault(major, 0);
            quotas.put(major, total == 0 ? 0 : Math.toIntExact((count * capacity + total - 1) / total));
        }
        return quotas;
    }
}
