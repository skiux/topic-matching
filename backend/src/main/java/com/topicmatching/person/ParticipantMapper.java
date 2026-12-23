package com.topicmatching.person;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.common.web.PageQuery;

/** What the administrator does with the list of participants; {@link PersonMapper} has what admissions need. */
@Mapper
interface ParticipantMapper {

    ParticipantDetails selectDetails(@Param("batchId") long batchId, @Param("studentId") long studentId);

    List<ParticipantDetails> selectPage(@Param("batchId") long batchId, @Param("query") ParticipantQuery query,
            @Param("page") PageQuery page);

    long count(@Param("batchId") long batchId, @Param("query") ParticipantQuery query);

    List<Long> selectStudentIds(long batchId);

    int insert(@Param("participants") List<Participant> participants);

    int updateMajor(Participant participant);

    /** Writes the status and who has changed it. */
    int updateStatus(Participant participant);

    int delete(Participant participant);
}
