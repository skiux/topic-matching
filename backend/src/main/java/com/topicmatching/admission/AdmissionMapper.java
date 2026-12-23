package com.topicmatching.admission;

import java.time.Instant;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.common.web.PageQuery;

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

    List<AdminAdmissionResponse> selectPage(@Param("batchId") long batchId, @Param("query") AdmissionQuery query,
            @Param("page") PageQuery page);

    long count(@Param("batchId") long batchId, @Param("query") AdmissionQuery query);

    /** @param keyword a part of the title or of the teacher's name; null for all topics */
    List<AssignableTopicResponse> selectAssignableTopics(@Param("batchId") long batchId,
            @Param("studentId") long studentId, @Param("keyword") String keyword, @Param("page") PageQuery page);

    long countAssignableTopics(@Param("batchId") long batchId, @Param("studentId") long studentId,
            @Param("keyword") String keyword);

    /** Inserts the admission and sets its generated id. */
    int insert(Admission admission);

    /** Writes the decision, but only if the row still has the expected status. */
    int updateDecision(@Param("admission") Admission admission, @Param("expected") AdmissionStatus expected);
}
