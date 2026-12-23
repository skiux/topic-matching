package com.topicmatching.application;

import java.time.Instant;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface ApplicationMapper {

    Application selectById(long id);

    /** The student's applications in all rounds of the batch, those of one round in the student's order. */
    List<Application> selectByStudent(@Param("batchId") long batchId, @Param("studentId") long studentId);

    /** For the student: with the topics, the latest round first, withdrawn ones at the end of their round. */
    List<StudentApplicationResponse> selectDetailsByStudent(@Param("batchId") long batchId,
            @Param("studentId") long studentId);

    List<Application> selectSubmittedByTopic(@Param("batchId") long batchId, @Param("topicId") long topicId);

    /** By topic, the order in which their counters are locked. */
    List<Application> selectSubmittedByRank(@Param("roundId") long roundId, @Param("rank") int rank);

    /** By topic, like {@link #selectSubmittedByRank}. */
    List<Application> selectSubmittedByRound(long roundId);

    /** Numbers the submitted applications of every student without gaps. */
    int updateRanks(@Param("roundId") long roundId, @Param("now") Instant now);

    /** Inserts the application and sets its generated id. */
    int insert(Application application);

    /** Writes everything that can change, but only if the row still has the expected status. */
    int update(@Param("application") Application application, @Param("expected") ApplicationStatus expected);
}
