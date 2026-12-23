package com.topicmatching.publication;

import java.time.Instant;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Param;

@Mapper
interface PublicationMapper {

    Publication selectById(long id);

    PublicationSummaryResponse selectSummary(long id);

    /** The latest first. */
    List<PublicationSummaryResponse> selectSummaries(long batchId);

    /**
     * The last version of the results; null if they have not been published.
     *
     * @param roundId null for the final results of the batch
     */
    Publication selectLatest(@Param("batchId") long batchId, @Param("roundId") Long roundId);

    /**
     * The effective admissions in the order of the student numbers.
     *
     * @param roundId only those that this dual selection round has led to; null for all of the batch
     */
    List<PublishedAdmissionResponse> selectAdmissions(@Param("batchId") long batchId, @Param("roundId") Long roundId);

    int countAllocationRuns(long batchId);

    /** Whether an admission of the batch has been made or ended after this moment. */
    boolean selectAdmissionsChangedSince(@Param("batchId") long batchId, @Param("time") Instant time);

    /** Inserts the publication and sets its generated id. */
    int insert(Publication publication);
}
