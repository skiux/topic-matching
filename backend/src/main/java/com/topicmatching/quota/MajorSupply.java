package com.topicmatching.quota;

/**
 * What the approved topics of a batch offer one major.
 *
 * @param quota      the sum of the effective quotas
 * @param occupied   the places taken by students of the major
 * @param freePlaces the sum over the topics of the smaller of the topic's and the major's free places
 * @param unmatched  the participants of the major without an admission
 */
public record MajorSupply(long majorId, String majorName, long quota, long occupied, long freePlaces,
        long unmatched) {

    /** Whether every unmatched participant of the major can find a place, as far as the numbers tell. */
    public boolean isSufficient() {
        return freePlaces >= unmatched;
    }
}
