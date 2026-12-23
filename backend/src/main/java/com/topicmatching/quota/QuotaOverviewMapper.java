package com.topicmatching.quota;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.common.web.PageQuery;
import com.topicmatching.quota.TopicQuotasResponse.MajorQuotaResponse;
import com.topicmatching.quota.TopicQuotasResponse.RoundLimitResponse;

/** Reads only. */
@Mapper
interface QuotaOverviewMapper {

    /** All teachers in the order of their numbers; {@code keyword} is a part of the number or name, or null. */
    List<TeacherQuotaResponse> selectTeacherPage(@Param("batchId") long batchId, @Param("keyword") String keyword,
            @Param("page") PageQuery page);

    long countTeachers(@Param("keyword") String keyword);

    List<TeacherQuotaResponse> selectTeachers(@Param("batchId") long batchId,
            @Param("teacherIds") List<Long> teacherIds);

    TopicCapacity selectTopic(long topicId);

    List<MajorQuotaResponse> selectMajorQuotas(long topicId);

    List<RoundLimitResponse> selectRoundLimits(long topicId);

    QuotaTotals selectTotals(long batchId);

    List<MajorSupply> selectMajorSupplies(long batchId);
}
