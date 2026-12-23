package com.topicmatching.application;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.application.TeacherApplicationsResponse.OwnTopicResponse;
import com.topicmatching.common.web.PageQuery;

/** Applications in dual selection rounds; teachers never see withdrawn ones and preferences for the allocation. */
@Mapper
interface TeacherApplicationMapper {

    /** The latest round first, then by rank. */
    List<TeacherApplicationResponse> selectPage(@Param("teacherId") long teacherId,
            @Param("query") TeacherApplicationQuery query, @Param("page") PageQuery page);

    long count(@Param("teacherId") long teacherId, @Param("query") TeacherApplicationQuery query);

    /** The approved topics of the teacher. */
    List<OwnTopicResponse> selectTopics(@Param("batchId") long batchId, @Param("teacherId") long teacherId);
}
