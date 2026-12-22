package com.topicmatching.quota;

import java.time.Instant;
import java.util.Map;

import lombok.Getter;
import lombok.Setter;

/** How many students of one major a topic may take; the override of the administrator replaces the calculated value. */
@Getter
@Setter
class MajorQuota {

    private Long majorId;
    private int calculatedQuota;
    private Integer overrideQuota;
    private Long overrideBy;
    private Instant overrideAt;
    private String overrideReason;
    private int occupied;

    int effectiveQuota() {
        return overrideQuota == null ? calculatedQuota : overrideQuota;
    }

    /** For the operation log. */
    Map<String, Integer> state() {
        return overrideQuota == null
                ? Map.of("calculated", calculatedQuota)
                : Map.of("calculated", calculatedQuota, "override", overrideQuota);
    }
}
