package com.topicmatching.publication;

import java.time.Instant;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;

import com.topicmatching.admission.AdmissionSource;
import com.topicmatching.person.MatchStatus;

/** The rows of the exported spreadsheet, in the order of the student numbers. */
@Mapper
interface ExportMapper {

    /** The effective admissions. */
    List<MatchedStudent> selectMatched(long batchId);

    /** The participants who are left to the administrators or have been excluded. */
    List<UnresolvedStudent> selectUnresolved(long batchId);

    /**
     * @param roundNo null for assignments by hand
     * @param time    when the student confirmed or, if there is nothing to confirm, when the admission was made
     */
    record MatchedStudent(String studentNo, String studentName, String majorName, String className,
            String topicTitle, String teacherNo, String teacherName, AdmissionSource source, Integer roundNo,
            Instant time) {
    }

    record UnresolvedStudent(String studentNo, String studentName, String majorName, String className,
            MatchStatus matchStatus) {
    }
}
