package com.topicmatching.allocation;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.allocation.algorithm.AllocationDetail;

@Mapper
interface AllocationMapper {

    AllocationRun selectRun(long id);

    /** Null if the round has never been frozen. */
    AllocationRun selectLatestRun(long roundId);

    /** Null if there is none; at most one run of a round is planned, and at most one is committed. */
    AllocationRun selectRunByStatus(@Param("roundId") long roundId, @Param("status") AllocationRunStatus status);

    /** In the order of processing. */
    List<AllocationDetail> selectDetails(long runId);

    /** Inserts the run and sets its generated id. */
    int insertRun(AllocationRun run);

    /** @param details at least one */
    int insertDetails(@Param("runId") long runId, @Param("details") List<AllocationDetail> details);

    /** Writes the end of a planned run, but only if it is still planned. */
    int updateEnd(AllocationRun run);

    /** Sets the ids of the admissions that the run has led to. */
    int updateAdmissionIds(long runId);
}
