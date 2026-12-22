package com.topicmatching.quota;

import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** Teacher quotas, topic capacities, major quotas and application limits. */
@Service
@RequiredArgsConstructor
public class QuotaService {

    private final QuotaMapper quotaMapper;

    /**
     * Creates the major quotas and application limits of a topic that has just been approved. They must
     * exist before they are used, because creating rows on demand leads to gap lock deadlocks
     * (docs/design/database.md, section 4).
     */
    @Transactional
    public void saveForApprovedTopic(long topicId) {
        TopicCapacity topic = quotaMapper.selectTopic(topicId);
        MajorQuotas.calculate(topic.getCapacity(), quotaMapper.selectEligibleMajors(topicId),
                participantsByMajor(topic.getBatchId()))
                .forEach((majorId, quota) -> quotaMapper.insertMajorQuota(topicId, majorId, quota));
        quotaMapper.insertApplicationLimits(topicId);
    }

    private Map<Long, Integer> participantsByMajor(long batchId) {
        return quotaMapper.selectParticipantCounts(batchId).stream()
                .collect(Collectors.toMap(MajorCount::getMajorId, MajorCount::getParticipants));
    }
}
