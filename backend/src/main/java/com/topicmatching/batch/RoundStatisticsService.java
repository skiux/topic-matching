package com.topicmatching.batch;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.admission.AdmissionStatus;
import com.topicmatching.application.ApplicationStatus;
import com.topicmatching.batch.RoundStatisticsMapper.StatusCount;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.person.MatchStatus;

import lombok.RequiredArgsConstructor;

/** Numbers about a round, for administrators (FR-04; decision 0008, item 8). */
@Service
@RequiredArgsConstructor
class RoundStatisticsService {

    private final RoundStatisticsMapper roundStatisticsMapper;
    private final RoundService roundService;

    /** From one snapshot, because the numbers are read one after the other. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RoundStatisticsResponse get(long roundId, String keyword, PageQuery page) {
        long batchId = roundService.get(roundId).getBatchId();
        return new RoundStatisticsResponse(
                byStatus(MatchStatus.class, roundStatisticsMapper.countParticipants(batchId)),
                byStatus(ApplicationStatus.class, roundStatisticsMapper.countApplications(roundId)),
                byStatus(AdmissionStatus.class, roundStatisticsMapper.countAdmissions(batchId, roundId)),
                roundStatisticsMapper.selectSettlement(roundId),
                new PageResult<>(roundStatisticsMapper.selectTopicPage(roundId, keyword, page),
                        roundStatisticsMapper.countTopics(roundId, keyword)));
    }

    /** With zero for the statuses that do not occur. */
    private static <E extends Enum<E>> Map<E, Long> byStatus(Class<E> type, List<StatusCount> counts) {
        Map<E, Long> numbers = new EnumMap<>(type);
        for (E status : type.getEnumConstants()) {
            numbers.put(status, 0L);
        }
        counts.forEach(count -> numbers.put(Enum.valueOf(type, count.status()), count.count()));
        return numbers;
    }
}
