package com.topicmatching.batch;

import java.time.Instant;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** What was left when a dual selection round was settled (BR-12); for audits only. */
@Mapper
interface SettlementMapper {

    /** Records the unmatched participants and the topics with free places as they are at this moment. */
    int insert(@Param("batchId") long batchId, @Param("roundId") long roundId, @Param("now") Instant now);
}
