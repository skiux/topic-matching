package com.topicmatching.allocation;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.allocation.AllocationInputMapper.TopicMajorPlaces;
import com.topicmatching.allocation.algorithm.AllocationInput;
import com.topicmatching.allocation.algorithm.AllocationInput.MajorQuota;
import com.topicmatching.allocation.algorithm.AllocationInput.Rules;
import com.topicmatching.allocation.algorithm.AllocationInput.Topic;
import com.topicmatching.batch.Round;
import com.topicmatching.person.MatchStatus;

import lombok.RequiredArgsConstructor;

/**
 * Reads the input of the allocation, in the same way for the plan and for the comparison before it is committed.
 * The parts are read one after the other, so the batch has to be locked exclusively.
 */
@Component
@RequiredArgsConstructor
class AllocationInputLoader {

    private final AllocationInputMapper allocationInputMapper;

    /** @param poolStatus UNMATCHED before the round is frozen, ALLOCATING afterwards */
    @Transactional(propagation = Propagation.MANDATORY)
    public AllocationInput load(Round round, MatchStatus poolStatus) {
        long batchId = round.getBatchId();
        Map<Long, List<MajorQuota>> majors = allocationInputMapper.selectTopicMajors(batchId).stream()
                .collect(Collectors.groupingBy(TopicMajorPlaces::topicId, Collectors.mapping(
                        places -> new MajorQuota(places.majorId(), places.remaining()), Collectors.toList())));
        List<Topic> topics = allocationInputMapper.selectTopics(batchId).stream()
                .map(topic -> new Topic(topic.topicId(), topic.teacherId(), topic.remaining(),
                        majors.getOrDefault(topic.topicId(), List.of()))).toList();
        return new AllocationInput(batchId, round.getId(), new Rules(round.getPreferenceLimit()),
                allocationInputMapper.selectStudents(batchId, poolStatus),
                allocationInputMapper.selectPreferences(batchId, round.getId(), poolStatus),
                topics,
                allocationInputMapper.selectTeachers(batchId),
                allocationInputMapper.selectExclusions(batchId, poolStatus));
    }
}
