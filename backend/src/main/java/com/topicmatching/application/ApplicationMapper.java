package com.topicmatching.application;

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

    /** Inserts the application and sets its generated id. */
    int insert(Application application);

    /** Writes everything that can change, but only if the row still has the expected status. */
    int update(@Param("application") Application application, @Param("expected") ApplicationStatus expected);
}
