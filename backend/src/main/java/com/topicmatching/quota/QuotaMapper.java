package com.topicmatching.quota;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface QuotaMapper {

    /** Those of the ids that belong to a teacher. */
    Set<Long> selectTeacherIds(List<Long> ids);

    TeacherQuota selectTeacherQuota(@Param("batchId") long batchId, @Param("teacherId") long teacherId);

    TeacherQuota selectTeacherQuotaForUpdate(@Param("batchId") long batchId, @Param("teacherId") long teacherId);

    /**
     * Inserts a quota of 0, or nothing if there is one already. Waits if another transaction is inserting it.
     *
     * @return the number of inserted rows
     */
    int insertTeacherQuotaIfMissing(@Param("batchId") long batchId, @Param("teacherId") long teacherId);

    TopicCapacity selectTopic(long topicId);

    TopicCapacity selectTopicForUpdate(long topicId);

    TopicPlaces selectPlaces(@Param("topicId") long topicId, @Param("majorId") long majorId);

    /**
     * The capacities of the teacher's valid topics together; stable while the teacher's quota is locked.
     *
     * @param exceptTopicId a topic that is left out; may be null
     */
    long selectValidCapacitySum(@Param("batchId") long batchId, @Param("teacherId") long teacherId,
            @Param("exceptTopicId") Long exceptTopicId);

    Set<Long> selectEligibleMajors(long topicId);

    /**
     * The participants per major: the counts frozen at the start of the first round, or the present ones
     * before that. Excluded participants count too, because they stay on the list.
     */
    List<MajorCount> selectParticipantCounts(long batchId);

    /** Freezes the present numbers for {@link #selectParticipantCounts}. */
    int insertParticipantCounts(@Param("batchId") long batchId, @Param("frozenAt") Instant frozenAt);

    /** In the order of the major ids, which is the locking order. */
    List<MajorQuota> selectMajorQuotasForUpdate(long topicId);

    /** The quotas of all approved topics of the batch; without locks. */
    List<TopicMajorQuota> selectApprovedTopicQuotas(long batchId);

    int updateCalculatedQuota(TopicMajorQuota quota);

    int insertMajorQuota(@Param("topicId") long topicId, @Param("majorId") long majorId,
            @Param("calculatedQuota") int calculatedQuota);

    int deleteMajorQuota(@Param("topicId") long topicId, @Param("majorId") long majorId);

    /** For the rounds of the batch that have a default limit and in which the topic has no limit yet. */
    int insertMissingApplicationLimits(long topicId);

    int updateTeacherCapacity(@Param("batchId") long batchId, @Param("teacherId") long teacherId,
            @Param("capacity") int capacity);

    int updateTopicCapacity(@Param("topicId") long topicId, @Param("capacity") int capacity);

    int updateMajorQuota(@Param("topicId") long topicId, @Param("quota") MajorQuota quota);
}
