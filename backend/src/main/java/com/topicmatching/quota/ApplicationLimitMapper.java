package com.topicmatching.quota;

import java.util.List;
import java.util.Set;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface ApplicationLimitMapper {

    /** Changes nothing if the limit has been reached. */
    int updateActiveCountUp(@Param("roundId") long roundId, @Param("topicId") long topicId);

    int updateActiveCountDown(@Param("roundId") long roundId, @Param("topicId") long topicId);

    /** For the approved topics of the batch that have no limit in the round yet. */
    int insertMissing(@Param("roundId") long roundId, @Param("limit") int limit);

    int updateLimit(@Param("roundId") long roundId, @Param("oldLimit") int oldLimit, @Param("newLimit") int newLimit);

    int deleteByLimit(@Param("roundId") long roundId, @Param("limit") int limit);

    int deleteByRound(long roundId);

    /** Those of the topics that belong to the batch. */
    Set<Long> selectTopicIds(@Param("batchId") long batchId, @Param("topicIds") List<Long> topicIds);

    /**
     * Those of the topics that are approved, locked in the order of their ids. Their rows also guard their
     * limits in the rounds that have not started.
     */
    Set<Long> selectApprovedForUpdate(List<Long> topicIds);

    /** Topics without a limit in the round are left out. */
    List<TopicLimitResponse> selectLimits(@Param("roundId") long roundId, @Param("topicIds") List<Long> topicIds);

    /** Replaces the limit if there is one. */
    int insertOrUpdateLimit(@Param("roundId") long roundId, @Param("limit") TopicLimit limit);
}
