package com.topicmatching.batch;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.batch.RoundStatisticsResponse.SettlementResponse;
import com.topicmatching.batch.RoundStatisticsResponse.TopicStatisticsResponse;
import com.topicmatching.common.web.PageQuery;

@Mapper
interface RoundStatisticsMapper {

    /** Only the statuses that occur. */
    record StatusCount(String status, long count) {
    }

    List<StatusCount> countParticipants(long batchId);

    List<StatusCount> countApplications(long roundId);

    List<StatusCount> countAdmissions(@Param("batchId") long batchId, @Param("roundId") long roundId);

    /** Null if the round has not been settled. */
    SettlementResponse selectSettlement(long roundId);

    /** @param keyword a part of the title or of the teacher's name; null for all topics */
    List<TopicStatisticsResponse> selectTopicPage(@Param("roundId") long roundId, @Param("keyword") String keyword,
            @Param("page") PageQuery page);

    long countTopics(@Param("roundId") long roundId, @Param("keyword") String keyword);
}
