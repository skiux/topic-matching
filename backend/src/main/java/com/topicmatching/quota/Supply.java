package com.topicmatching.quota;

import java.util.List;

/**
 * The free places of a batch against the participants who need one (BR-08, decision 0007, item 8).
 *
 * @param freePlaces the free places of all approved topics
 * @param unmatched  the participants without an admission
 * @param majors     every major that has participants or is eligible for an approved topic
 */
public record Supply(long freePlaces, long unmatched, List<MajorSupply> majors) {

    /** Whether every unmatched participant can find a place, as far as the numbers tell. */
    public boolean isSufficient() {
        return freePlaces >= unmatched;
    }
}
