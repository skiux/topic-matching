package com.topicmatching.person;

import java.util.Collection;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface PersonMapper {

    Long selectStudentId(long userId);

    Long selectTeacherId(long userId);

    List<Major> selectParticipantMajors(long batchId);

    int countMajors(@Param("ids") Collection<Long> ids);

    Participant selectParticipant(@Param("batchId") long batchId, @Param("studentId") long studentId);

    Participant selectParticipantForUpdate(@Param("batchId") long batchId, @Param("studentId") long studentId);

    int updateMatchStatus(Participant participant);
}
