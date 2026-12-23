package com.topicmatching.admission;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.person.PersonService;
import com.topicmatching.quota.QuotaService;

import lombok.RequiredArgsConstructor;

/** The admissions for the pages of everybody whom they concern; students do not see those of others (BR-03). */
@Service
@RequiredArgsConstructor
class AdmissionOverviewService {

    private final AdmissionMapper admissionMapper;
    private final BatchGuard batchGuard;
    private final PersonService personService;
    private final QuotaService quotaService;
    private final Clock clock;

    /** All admissions of the student in the batch, also those that have ended, the latest first. */
    @Transactional(readOnly = true)
    public List<StudentAdmissionResponse> listForStudent(long userId, long batchId) {
        long studentId = personService.getStudentId(userId);
        personService.getParticipation(batchId, studentId);
        return admissionMapper.selectForStudent(batchId, studentId, clock.instant());
    }

    /** The students that have a place in the teacher's topics, whatever the source of the admission. */
    @Transactional(readOnly = true)
    public List<TeacherAdmissionResponse> listForTeacher(long userId, long batchId) {
        long teacherId = personService.getTeacherId(userId);
        quotaService.getTeacherQuota(batchId, teacherId);
        return admissionMapper.selectForTeacher(batchId, teacherId);
    }

    /** The pending and effective admissions of the batch, by student number. */
    @Transactional(readOnly = true)
    public PageResult<AdminAdmissionResponse> listForAdmin(long batchId, AdmissionQuery query, PageQuery page) {
        batchGuard.requireExists(batchId);
        return new PageResult<>(admissionMapper.selectPage(batchId, query, page),
                admissionMapper.count(batchId, query));
    }

    /** What the administrator can choose from for the student, topics with a free place first. */
    @Transactional(readOnly = true)
    public PageResult<AssignableTopicResponse> listAssignableTopics(long batchId, long studentId, String keyword,
            PageQuery page) {
        if (personService.getParticipant(batchId, studentId).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return new PageResult<>(admissionMapper.selectAssignableTopics(batchId, studentId, keyword, page),
                admissionMapper.countAssignableTopics(batchId, studentId, keyword));
    }
}
