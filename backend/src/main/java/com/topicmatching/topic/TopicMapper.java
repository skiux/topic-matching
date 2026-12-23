package com.topicmatching.topic;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface TopicMapper {

    Topic selectById(long id);

    /** Locks the row only; read the topic afterwards, so that its majors are the present ones too. */
    Long selectIdForUpdate(long id);

    /** Without the withdrawn topics. */
    List<Topic> selectByTeacher(@Param("batchId") long batchId, @Param("teacherId") long teacherId);

    /** Inserts the topic without its majors and sets its generated id. */
    int insert(Topic topic);

    /** Writes everything that can change except the majors and the occupied places. */
    int update(Topic topic);

    int insertEligibleMajors(@Param("topicId") long topicId, @Param("majorIds") List<Long> majorIds);

    int deleteEligibleMajors(long topicId);
}
