package com.topicmatching.quota;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;

/**
 * The free places of a batch against the participants who need one (BR-08, decision 0007, item 8).
 *
 * @param freePlaces the free places of all approved topics
 * @param unmatched  the participants without an admission
 * @param majors     every major that has participants or is eligible for an approved topic
 */
public record Supply(long freePlaces, long unmatched, List<MajorSupply> majors) {

    /** In the result of {@link #requireConfirmed} if there was something to confirm. */
    public static final String SHORT_MAJORS = "shortMajors";

    /** Whether every unmatched participant can find a place, as far as the numbers tell. */
    public boolean isSufficient() {
        return freePlaces >= unmatched;
    }

    /** Refuses to begin the first round with too few places in total. */
    public void requireSufficient() {
        if (!isSufficient()) {
            throw new BusinessException(ErrorCode.SUPPLY_INSUFFICIENT, "全部题目的可录名额少于未匹配的学生，请先调整名额或题目",
                    List.of(places("合计", freePlaces, unmatched)));
        }
    }

    /**
     * Refuses to go on with too few places, in total or for a major, until the administrator confirms it.
     *
     * @param confirmationReason why to go on in spite of that; null if it has not been confirmed
     * @return the confirmed numbers for the business log; empty if there are enough places
     */
    public Map<String, Object> requireConfirmed(String confirmationReason) {
        List<MajorSupply> shortMajors = majors.stream().filter(major -> !major.isSufficient()).toList();
        if (isSufficient() && shortMajors.isEmpty()) {
            return Map.of();
        }
        if (confirmationReason == null) {
            List<ErrorItem> warnings = new ArrayList<>();
            if (!isSufficient()) {
                warnings.add(places("合计", freePlaces, unmatched));
            }
            shortMajors.forEach(major ->
                    warnings.add(places(major.majorName(), major.freePlaces(), major.unmatched())));
            throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "可录名额少于未匹配的学生，确认并填写原因后可以继续", warnings);
        }
        return Map.of("freePlaces", freePlaces, "unmatched", unmatched, SHORT_MAJORS,
                shortMajors.stream().map(major -> Map.of("majorId", major.majorId(),
                        "freePlaces", major.freePlaces(), "unmatched", major.unmatched())).toList());
    }

    private static ErrorItem places(String name, long freePlaces, long unmatched) {
        return new ErrorItem(null, name + "：可录名额 " + freePlaces + " / 未匹配人数 " + unmatched);
    }
}
