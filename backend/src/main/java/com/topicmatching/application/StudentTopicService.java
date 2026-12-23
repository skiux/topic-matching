package com.topicmatching.application;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.application.StudentTopicsResponse.CurrentRoundResponse;
import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.person.MatchStatus;
import com.topicmatching.person.Participant;
import com.topicmatching.person.PersonService;

import lombok.RequiredArgsConstructor;

/**
 * What a student can choose from in the present round (FR-11). The reasons why something is not possible are the
 * error codes of {@link ApplicationService}, which checks everything again when an application is submitted.
 */
@Service
@RequiredArgsConstructor
class StudentTopicService {

    private final StudentTopicMapper studentTopicMapper;
    private final ApplicationMapper applicationMapper;
    private final PersonService personService;
    private final RoundService roundService;

    /** From one snapshot, because the topics, their number and the student's applications are read one by one. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentTopicsResponse list(long userId, StudentTopicQuery query, PageQuery page) {
        long batchId = query.batchId();
        Participant student = personService.getParticipation(batchId, personService.getStudentId(userId));
        Round round = roundService.getCurrent(batchId).orElse(null);
        if (round == null) {
            return new StudentTopicsResponse(null, new PageResult<>(List.of(), 0));
        }
        PageResult<StudentTopic> topics = new PageResult<>(
                studentTopicMapper.selectPage(round, student, query, page),
                studentTopicMapper.count(round, student, query));
        return new StudentTopicsResponse(getCurrentRound(round, student), topics.map(StudentTopicResponse::of));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentTopicDetailResponse get(long userId, long topicId) {
        Long batchId = studentTopicMapper.selectBatchId(topicId);
        if (batchId == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        Participant student = personService.getParticipation(batchId, personService.getStudentId(userId));
        StudentTopic topic = roundService.getCurrent(batchId)
                .map(round -> studentTopicMapper.selectById(round, student, topicId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return StudentTopicDetailResponse.of(topic, studentTopicMapper.selectEligibleMajors(topicId));
    }

    private CurrentRoundResponse getCurrentRound(Round round, Participant student) {
        int active = (int) applicationMapper.selectByStudent(round.getBatchId(), student.getStudentId()).stream()
                .filter(application -> application.getRoundId() == round.getId() && application.isActive()).count();
        ErrorCode reason = student.errorUnless(MatchStatus.UNMATCHED);
        if (!round.isFilling()) {
            reason = ErrorCode.STAGE_CLOSED;
        } else if (reason == null && active >= round.getPreferenceLimit()) {
            reason = ErrorCode.PREFERENCE_LIMIT_REACHED;
        }
        return new CurrentRoundResponse(round.getId(), round.getRoundNo(), round.getStage(),
                round.getPreferenceLimit(), active, reason);
    }
}
