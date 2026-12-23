package com.topicmatching.allocation;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.allocation.algorithm.AllocationDetail;

@Mapper
interface AllocationMapper {

    /** Null if there is none; at most one run of a round is planned, and at most one is committed. */
    AllocationRun selectRunByStatus(@Param("roundId") long roundId, @Param("status") AllocationRunStatus status);

    int countRuns(long roundId);

    /** Inserts the run and sets its generated id. */
    int insertRun(AllocationRun run);

    /** @param details at least one */
    int insertDetails(@Param("runId") long runId, @Param("details") List<AllocationDetail> details);
}
