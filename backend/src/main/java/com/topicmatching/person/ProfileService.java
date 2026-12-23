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

    @Transactional(readOnly = true)
    public TeacherProfileResponse getTeacher(long userId) {
        return profileMapper.selectTeacher(userId);
    }

    @WriteTransaction
    public TeacherProfileResponse updateTeacher(long userId, UpdateTeacherProfileRequest profile) {
        profileMapper.updateTeacher(userId, profile);
        return profileMapper.selectTeacher(userId);
    }

    @Transactional(readOnly = true)
    public StudentProfileResponse getStudent(long userId) {
        return profileMapper.selectStudent(userId);
    }

    @WriteTransaction
    public StudentProfileResponse updateStudent(long userId, String profile) {
        profileMapper.updateStudent(userId, profile);
        return profileMapper.selectStudent(userId);
    }
}
