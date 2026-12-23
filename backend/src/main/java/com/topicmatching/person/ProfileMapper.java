package com.topicmatching.person;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** What students and teachers maintain themselves. */
@Mapper
interface ProfileMapper {

    TeacherProfileResponse selectTeacher(long teacherId);

    int updateTeacher(@Param("teacherId") long teacherId, @Param("profile") UpdateTeacherProfileRequest profile);

    StudentProfileResponse selectStudent(long studentId);

    int updateStudent(@Param("studentId") long studentId, @Param("profile") String profile);
}
