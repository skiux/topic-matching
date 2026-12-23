package com.topicmatching.person;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.transaction.WriteTransaction;

import lombok.RequiredArgsConstructor;

/** What students and teachers write about themselves (section 4.4 of the requirements specification). */
@Service
@RequiredArgsConstructor
class ProfileService {

    private final ProfileMapper profileMapper;
    private final PersonService personService;

    @Transactional(readOnly = true)
    public TeacherProfileResponse getTeacher(long userId) {
        return profileMapper.selectTeacher(personService.getTeacherId(userId));
    }

    @WriteTransaction
    public TeacherProfileResponse updateTeacher(long userId, UpdateTeacherProfileRequest profile) {
        long teacherId = personService.getTeacherId(userId);
        profileMapper.updateTeacher(teacherId, profile);
        return profileMapper.selectTeacher(teacherId);
    }

    @Transactional(readOnly = true)
    public StudentProfileResponse getStudent(long userId) {
        return profileMapper.selectStudent(personService.getStudentId(userId));
    }

    @WriteTransaction
    public StudentProfileResponse updateStudent(long userId, String profile) {
        long studentId = personService.getStudentId(userId);
        profileMapper.updateStudent(studentId, profile);
        return profileMapper.selectStudent(studentId);
    }
}
