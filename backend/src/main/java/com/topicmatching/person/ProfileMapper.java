package com.topicmatching.person;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** What students and teachers maintain themselves, by their accounts. */
@Mapper
interface ProfileMapper {

    TeacherProfileResponse selectTeacher(long userId);

    int updateTeacher(@Param("userId") long userId, @Param("profile") UpdateTeacherProfileRequest profile);

    StudentProfileResponse selectStudent(long userId);

    int updateStudent(@Param("userId") long userId, @Param("profile") String profile);
}
