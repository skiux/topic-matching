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

    /** How many results have been changed since the run was committed. */
    int countChanged(long runId);

    /** Whether the admissions are for other students or topics than the details that have led to them. */
    boolean selectAdmissionsDiffer(long runId);

    long selectBatchSeed(long batchId);

    /** The result of a student in the committed run of the batch; null if there is none. */
    AllocationDetailView selectCommittedDetail(@Param("batchId") long batchId, @Param("studentId") long studentId);
}
