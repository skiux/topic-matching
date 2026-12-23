package com.topicmatching.application;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.batch.Round;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.person.Participant;

/** Published topics that are open to the student's major, with the numbers of the round. */
@Mapper
interface StudentTopicMapper {

    List<StudentTopic> selectPage(@Param("round") Round round, @Param("student") Participant student,
            @Param("query") StudentTopicQuery query, @Param("page") PageQuery page);

    long count(@Param("round") Round round, @Param("student") Participant student,
            @Param("query") StudentTopicQuery query);

    /** With all details; null if the student cannot see the topic. */
    StudentTopic selectById(@Param("round") Round round, @Param("student") Participant student,
            @Param("topicId") long topicId);

    /** The names of the majors that the topic is open to. */
    List<String> selectEligibleMajors(long topicId);

    Long selectBatchId(long topicId);
}
