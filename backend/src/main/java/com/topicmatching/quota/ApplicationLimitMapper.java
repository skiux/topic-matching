package com.topicmatching.quota;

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
}
