package com.topicmatching.allocation;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.allocation.algorithm.AllocationInput.Exclusion;
import com.topicmatching.allocation.algorithm.AllocationInput.Preference;
import com.topicmatching.allocation.algorithm.AllocationInput.Student;
import com.topicmatching.allocation.algorithm.AllocationInput.Teacher;
import com.topicmatching.person.MatchStatus;

/** The present data of an allocation (docs/design/allocation.md, section 3.1), in any order. */
@Mapper
interface AllocationInputMapper {

    /** Whether a dual selection round is not closed or has applications that nobody has decided on. */
    boolean selectDualSelectionUnfinished(long batchId);

    List<Student> selectStudents(@Param("batchId") long batchId, @Param("poolStatus") MatchStatus poolStatus);

    List<Preference> selectPreferences(@Param("batchId") long batchId, @Param("roundId") long roundId,
            @Param("poolStatus") MatchStatus poolStatus);

    /** The approved topics, also those without a free place. */
    List<TopicPlaces> selectTopics(long batchId);

    List<TopicMajorPlaces> selectTopicMajors(long batchId);

    List<Teacher> selectTeachers(long batchId);

    /** The pairs of a student and a topic that the student cannot get (BR-17). */
    List<Exclusion> selectExclusions(@Param("batchId") long batchId, @Param("poolStatus") MatchStatus poolStatus);

    record TopicPlaces(long topicId, long teacherId, int remaining) {
    }

    record TopicMajorPlaces(long topicId, long majorId, int remaining) {
    }
}
