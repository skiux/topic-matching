package com.topicmatching.admission;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.person.PersonService;

import lombok.RequiredArgsConstructor;

/** The admissions for the pages of students and teachers; nobody else sees pending ones (BR-03). */
@Service
@RequiredArgsConstructor
class AdmissionOverviewService {

    private final AdmissionMapper admissionMapper;
    private final PersonService personService;
    private final Clock clock;

    /** All admissions of the student in the batch, also those that have ended, the latest first. */
    @Transactional(readOnly = true)
    public List<StudentAdmissionResponse> listForStudent(long userId, long batchId) {
        long studentId = personService.getStudentId(userId);
        personService.getParticipation(batchId, studentId);
        return admissionMapper.selectForStudent(batchId, studentId, clock.instant());
    }
}
