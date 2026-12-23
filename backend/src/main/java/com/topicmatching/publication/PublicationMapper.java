package com.topicmatching.publication;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface PublicationMapper {

    Publication selectById(long id);

    PublicationSummaryResponse selectSummary(long id);

    /** The latest first. */
    List<PublicationSummaryResponse> selectSummaries(long batchId);

    /** The last version of the results of a round; null if they have not been published. */
    Publication selectLatest(long roundId);

    /** The effective admissions that a dual selection round has led to, in the order of the student numbers. */
    List<PublishedAdmissionResponse> selectAdmissions(long roundId);

    /** Inserts the publication and sets its generated id. */
    int insert(Publication publication);
}
