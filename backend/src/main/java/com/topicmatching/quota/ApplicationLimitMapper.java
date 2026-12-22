package com.topicmatching.quota;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface ApplicationLimitMapper {

    /** Changes nothing if the limit has been reached. */
    int updateActiveCountUp(@Param("roundId") long roundId, @Param("topicId") long topicId);

    int updateActiveCountDown(@Param("roundId") long roundId, @Param("topicId") long topicId);
}
