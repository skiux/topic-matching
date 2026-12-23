package com.topicmatching.batch;

import java.time.Instant;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.topicmatching.admission.AdmissionStatus;
import com.topicmatching.application.ApplicationStatus;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.person.MatchStatus;

/**
 * How a round is going.
 *
 * @param participants the participants of the batch at present
 * @param applications the applications in the round
 * @param admissions   the admissions that the round has led to
 * @param settlement   what was left when the round was settled; null before that
 * @param topics       the published topics, those with the most applications first
 */
record RoundStatisticsResponse(Map<MatchStatus, Long> participants, Map<ApplicationStatus, Long> applications,
        Map<AdmissionStatus, Long> admissions, @Nullable SettlementResponse settlement,
        PageResult<TopicStatisticsResponse> topics) {

    /**
     * @param unmatched  the participants without an admission
     * @param freePlaces the free places of the topics that could still take students
     */
    record SettlementResponse(long unmatched, long freePlaces, Instant settledAt) {
    }

    /**
     * @param applicationLimit   null if the round has not set it yet
     * @param activeApplications how many applications count for the limit; the choices add up to it
     */
    record TopicStatisticsResponse(long id, String title, String teacherName, int capacity, int occupied,
            @Nullable Integer applicationLimit, int activeApplications, int firstChoices, int secondChoices,
            int thirdChoices) {
    }
}
