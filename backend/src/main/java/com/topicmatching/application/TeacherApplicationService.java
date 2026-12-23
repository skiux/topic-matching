package com.topicmatching.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.application.TeacherApplicationsResponse.ProcessedRoundResponse;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.batch.StageService;
import com.topicmatching.batch.StageWindow;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.TeacherQuota;

import lombok.RequiredArgsConstructor;

/** What a teacher sees while deciding on applications (FR-09). */
@Service
@RequiredArgsConstructor
class TeacherApplicationService {

    private final TeacherApplicationMapper teacherApplicationMapper;
    private final PersonService personService;
    private final QuotaService quotaService;
    private final RoundService roundService;
    private final StageService stageService;

    /** From one snapshot, because the applications, their number and the places are read one after the other. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TeacherApplicationsResponse list(long userId, TeacherApplicationQuery query, PageQuery page) {
        long teacherId = personService.getTeacherId(userId);
        TeacherQuota quota = quotaService.getTeacherQuota(query.batchId(), teacherId);
        if (query.topicId() != null && quotaService.getTeacherId(query.topicId()) != teacherId) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return new TeacherApplicationsResponse(
                roundService.getCurrent(query.batchId()).map(this::describe).orElse(null),
                quota.getCapacity(), quota.getOccupied(),
                teacherApplicationMapper.selectTopics(query.batchId(), teacherId),
                new PageResult<>(teacherApplicationMapper.selectPage(teacherId, query, page),
                        teacherApplicationMapper.count(teacherId, query)));
    }

    private ProcessedRoundResponse describe(Round round) {
        int rank = round.getStage().processedRank();
        return new ProcessedRoundResponse(round.getRoundNo(), round.getStage(),
                stageService.getCurrentStage(round.getId()).map(StageWindow::endAt).orElse(null), rank,
                rank > 0 && stageService.isOpen(round.getId()));
    }
}
