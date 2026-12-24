package com.topicmatching.person;

import java.util.Collection;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface PersonMapper {

    Long selectStudentId(long userId);

    Long selectTeacherId(long userId);

    String selectName(long userId);

    List<Major> selectParticipantMajors(long batchId);

    int countMajors(@Param("ids") Collection<Long> ids);

    Participant selectParticipant(@Param("batchId") long batchId, @Param("studentId") long studentId);

    Participant selectParticipantForUpdate(@Param("batchId") long batchId, @Param("studentId") long studentId);

    int countParticipants(long batchId);

    boolean selectUnmatchedExists(long batchId);

    boolean selectUnsettledExists(long batchId);

    List<Student> selectStudentsByNumber(@Param("numbers") Collection<String> numbers);

    Student selectStudentForUpdate(long id);

    int updateStudentMajor(Student student);

    List<Teacher> selectTeachersByNumber(@Param("numbers") Collection<String> numbers);

    int insertStudents(@Param("students") List<Student> students);

    int insertTeachers(@Param("teachers") List<Teacher> teachers);

    /** Updates the name and the class. */
    int updateStudent(Student student);

    /** Updates the name and, unless they are null, the title and the research area. */
    int updateTeacher(Teacher teacher);

    int updateMatchStatus(Participant participant);

    int updateMatchStatuses(@Param("batchId") long batchId, @Param("from") MatchStatus from,
            @Param("to") MatchStatus to);
}
