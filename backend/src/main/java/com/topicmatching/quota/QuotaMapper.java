package com.topicmatching.quota;

import java.util.List;
import java.util.Set;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface QuotaMapper {

    TopicCapacity selectTopic(long topicId);

    Set<Long> selectEligibleMajors(long topicId);

    /** Counts the present participants, excluded ones included, because they stay on the list. */
    List<MajorCount> selectParticipantCounts(long batchId);

    int insertMajorQuota(@Param("topicId") long topicId, @Param("majorId") long majorId,
            @Param("calculatedQuota") int calculatedQuota);

    /** One row per round of the batch that has a default limit. */
    int insertApplicationLimits(long topicId);
}
