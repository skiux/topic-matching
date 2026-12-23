package com.topicmatching.application;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.Round;
import com.topicmatching.batch.RoundService;
import com.topicmatching.batch.StageService;
import com.topicmatching.batch.StageWindow;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.person.MatchStatus;
import com.topicmatching.person.Participant;
import com.topicmatching.person.PersonService;

import lombok.RequiredArgsConstructor;

/**
 * What a student sees while choosing topics (FR-11, FR-12): the topics, the own applications and what the present
 * round allows. The reasons why something is not possible are the error codes of {@link ApplicationService}, which
 * checks everything again when an application is submitted.
 */
@Service
@RequiredArgsConstructor
class StudentSelectionService {

    private final StudentTopicMapper studentTopicMapper;
    private final ApplicationMapper applicationMapper;
    private final PersonService personService;
    private final RoundService roundService;
    private final StageService stageService;

    /** From one snapshot, because the topics, their number and the student's applications are read one by one. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentTopicsResponse listTopics(long userId, StudentTopicQuery query, PageQuery page) {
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
    public StudentTopicDetailResponse getTopic(long userId, long topicId) {
        Long batchId = studentTopicMapper.selectBatchId(topicId);
        if (batchId == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        Participant student = personService.getParticipation(batchId, personService.getStudentId(userId));
        Round round = roundService.getCurrent(batchId).orElse(null);
        StudentTopic topic = round == null ? null : studentTopicMapper.selectById(round, student, topicId);
        if (topic == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return StudentTopicDetailResponse.of(getCurrentRound(round, student), topic,
                studentTopicMapper.selectEligibleMajors(topicId));
    }

    /** The student's applications in all rounds of the batch. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StudentApplicationsResponse listApplications(long userId, long batchId) {
        Participant student = personService.getParticipation(batchId, personService.getStudentId(userId));
        return new StudentApplicationsResponse(
                roundService.getCurrent(batchId).map(round -> getCurrentRound(round, student)).orElse(null),
                applicationMapper.selectDetailsByStudent(batchId, student.getStudentId()));
    }

    private CurrentRoundResponse getCurrentRound(Round round, Participant student) {
        int active = (int) applicationMapper.selectByStudent(round.getBatchId(), student.getStudentId()).stream()
                .filter(application -> application.getRoundId() == round.getId() && application.isActive()).count();
        StageWindow window = stageService.getCurrentStage(round.getId()).orElse(null);
        ErrorCode reason = student.errorUnless(MatchStatus.UNMATCHED);
        if (!round.isFilling() || !stageService.isOpen(round.getId())) {
            reason = ErrorCode.STAGE_CLOSED;
        } else if (reason == null && active >= round.getPreferenceLimit()) {
            reason = ErrorCode.PREFERENCE_LIMIT_REACHED;
        }
        return new CurrentRoundResponse(round.getId(), round.getRoundNo(), round.getStage(),
                window == null ? null : window.endAt(), round.getPreferenceLimit(), active, reason);
    }
}
