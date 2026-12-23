package com.topicmatching.allocation;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.common.web.PageQuery;

/** The runs and their details as the administrators see them. */
@Mapper
interface AllocationOverviewMapper {

    int countStudentsWithPreferences(long roundId);

    /** The latest first. */
    List<AllocationRunResponse> selectRuns(long roundId);

    AllocationRunResponse selectRun(long id);

    /** In the order of processing. */
    List<AllocationDetailView> selectDetailPage(@Param("runId") long runId,
            @Param("query") AllocationDetailQuery query, @Param("page") PageQuery page);

    long countDetails(@Param("runId") long runId, @Param("query") AllocationDetailQuery query);
}
