package com.topicmatching.quota;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Adds a number to the occupied places; an increase changes nothing if there is no place left. */
@Mapper
interface PlaceMapper {

    int updateTeacherOccupied(@Param("batchId") long batchId, @Param("teacherId") long teacherId,
            @Param("change") int change);

    int updateTopicOccupied(@Param("topicId") long topicId, @Param("change") int change);

    int updateMajorOccupied(@Param("topicId") long topicId, @Param("majorId") long majorId,
            @Param("change") int change);
}
