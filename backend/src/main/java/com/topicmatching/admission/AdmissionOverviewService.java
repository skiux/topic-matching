package com.topicmatching.admission;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.person.PersonService;
import com.topicmatching.quota.QuotaService;

import lombok.RequiredArgsConstructor;

/** The admissions for the pages of students and teachers; nobody else sees pending ones (BR-03). */
@Service
@RequiredArgsConstructor
class AdmissionOverviewService {

    private final AdmissionMapper admissionMapper;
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
}
