package com.topicmatching.person;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The own profile of a teacher or student. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class ProfileController {

    private final ProfileService profileService;

    @GetMapping("/teacher/profile")
    TeacherProfileResponse getTeacher(@AuthenticationPrincipal CurrentUser teacher) {
        return profileService.getTeacher(teacher.getId());
    }

    @PutMapping("/teacher/profile")
    TeacherProfileResponse updateTeacher(@AuthenticationPrincipal CurrentUser teacher,
            @Valid @RequestBody UpdateTeacherProfileRequest request) {
        return profileService.updateTeacher(teacher.getId(), request);
    }

    @GetMapping("/student/profile")
    StudentProfileResponse getStudent(@AuthenticationPrincipal CurrentUser student) {
        return profileService.getStudent(student.getId());
    }

    @PutMapping("/student/profile")
    StudentProfileResponse updateStudent(@AuthenticationPrincipal CurrentUser student,
            @Valid @RequestBody UpdateStudentProfileRequest request) {
        return profileService.updateStudent(student.getId(), request.profile());
    }
}
