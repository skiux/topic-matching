package com.topicmatching.allocation;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.RoundService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.QuotaOverviewService;
import com.topicmatching.quota.SupplyResponse;

import lombok.RequiredArgsConstructor;

/** The plans of the allocation for the administrators, and the own result for a student. */
@Service
@RequiredArgsConstructor
class AllocationOverviewService {

    private final AllocationOverviewMapper allocationOverviewMapper;
    private final RoundService roundService;
    private final PersonService personService;
    private final QuotaOverviewService quotaOverviewService;

    /** From one snapshot, because the parts are read one after the other. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AllocationOverviewResponse get(long roundId) {
        long batchId = roundService.get(roundId).getBatchId();
        return new AllocationOverviewResponse(allocationOverviewMapper.countStudentsWithPreferences(roundId),
                SupplyResponse.of(quotaOverviewService.getSupply(batchId)),
                allocationOverviewMapper.selectRuns(roundId));
    }

    @Transactional(readOnly = true)
    public AllocationRunResponse getRun(long runId) {
        return selectRun(runId);
    }

    @Transactional(readOnly = true)
    public PageResult<AllocationDetailResponse> listDetails(long runId, AllocationDetailQuery query, PageQuery page) {
        selectRun(runId);
        return new PageResult<>(allocationOverviewMapper.selectDetailPage(runId, query, page),
                allocationOverviewMapper.countDetails(runId, query)).map(AllocationDetailResponse::of);
    }

    /** Nobody but the administrators sees a plan before it is committed (decision 0019, item 4). */
    @Transactional(readOnly = true)
    public StudentAllocationResultResponse getForStudent(long userId, long batchId) {
        long studentId = personService.getStudentId(userId);
        personService.getParticipation(batchId, studentId);
        AllocationDetailView detail = allocationOverviewMapper.selectCommittedDetail(batchId, studentId);
        if (detail == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "没有您的调剂结果");
        }
        return StudentAllocationResultResponse.of(detail);
    }

    private AllocationRunResponse selectRun(long runId) {
        AllocationRunResponse run = allocationOverviewMapper.selectRun(runId);
        if (run == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return run;
    }
}
