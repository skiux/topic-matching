package com.topicmatching.person;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface PersonMapper {

    Long selectStudentId(long userId);

    Participant selectParticipant(@Param("batchId") long batchId, @Param("studentId") long studentId);

    Participant selectParticipantForUpdate(@Param("batchId") long batchId, @Param("studentId") long studentId);
}
