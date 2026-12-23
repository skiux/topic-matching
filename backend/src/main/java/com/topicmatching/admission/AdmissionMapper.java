package com.topicmatching.admission;

import java.time.Instant;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface AdmissionMapper {

    Admission selectById(long id);

    /** The pending admission that belongs to an application. */
    Admission selectPendingByApplication(long applicationId);

    List<Admission> selectPendingByRound(long roundId);

    /** The latest first. */
    List<StudentAdmissionResponse> selectForStudent(@Param("batchId") long batchId,
            @Param("studentId") long studentId, @Param("now") Instant now);

    /** The pending and effective admissions to the teacher's topics, by topic and student number. */
    List<TeacherAdmissionResponse> selectForTeacher(@Param("batchId") long batchId,
            @Param("teacherId") long teacherId);

    /** Inserts the admission and sets its generated id. */
    int insert(Admission admission);

    /** Writes the decision, but only if the row still has the expected status. */
    int updateDecision(@Param("admission") Admission admission, @Param("expected") AdmissionStatus expected);
}
