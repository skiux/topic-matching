package com.topicmatching.quota;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;

import lombok.RequiredArgsConstructor;

/** Quotas, capacities and the places taken, for the pages of the administrator and the supply check. */
@Service
@RequiredArgsConstructor
public class QuotaOverviewService {

    private final QuotaOverviewMapper quotaOverviewMapper;
    private final BatchGuard batchGuard;

    /** @param keyword a part of the teacher's number or name; null for all teachers */
    @Transactional(readOnly = true)
    public PageResult<TeacherQuotaResponse> listTeachers(long batchId, String keyword, PageQuery page) {
        batchGuard.requireExists(batchId);
        return new PageResult<>(quotaOverviewMapper.selectTeacherPage(batchId, keyword, page),
                quotaOverviewMapper.countTeachers(keyword));
    }

    @Transactional(readOnly = true)
    public List<TeacherQuotaResponse> listTeachers(long batchId, List<Long> teacherIds) {
        return quotaOverviewMapper.selectTeachers(batchId, teacherIds);
    }

    /** From one snapshot, because the parts are read one after the other. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TopicQuotasResponse getTopic(long topicId) {
        TopicCapacity topic = quotaOverviewMapper.selectTopic(topicId);
        if (topic == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return new TopicQuotasResponse(topicId, topic.getCapacity(), topic.getOccupied(),
                quotaOverviewMapper.selectMajorQuotas(topicId), quotaOverviewMapper.selectRoundLimits(topicId));
    }

    /** From one snapshot, like {@link #getTopic}. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public QuotaStatisticsResponse getStatistics(long batchId) {
        batchGuard.requireExists(batchId);
        QuotaTotals totals = quotaOverviewMapper.selectTotals(batchId);
        return QuotaStatisticsResponse.of(totals, supply(batchId, totals));
    }

    /** The basis of the supply check. It can only be relied on while the batch is locked exclusively. */
    @Transactional(readOnly = true)
    public Supply getSupply(long batchId) {
        return supply(batchId, quotaOverviewMapper.selectTotals(batchId));
    }

    private Supply supply(long batchId, QuotaTotals totals) {
        List<MajorSupply> majors = quotaOverviewMapper.selectMajorSupplies(batchId);
        return new Supply(totals.topicCapacity() - totals.topicOccupied(),
                majors.stream().mapToLong(MajorSupply::unmatched).sum(), majors);
    }
}
