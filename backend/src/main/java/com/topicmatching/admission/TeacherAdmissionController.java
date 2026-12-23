package com.topicmatching.admission;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import lombok.RequiredArgsConstructor;

/** Admissions to the teacher's topics (FR-10). */
@RestController
@RequestMapping("/api/teacher")
@RequiredArgsConstructor
class TeacherAdmissionController {

    private final AdmissionService admissionService;

    @PostMapping("/applications/{id}/admit")
    AdmissionResponse admit(@AuthenticationPrincipal CurrentUser teacher, @PathVariable long id) {
        return AdmissionResponse.of(admissionService.admit(teacher.getId(), id));
    }
}
