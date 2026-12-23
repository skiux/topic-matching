package com.topicmatching.application;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.web.PageQuery;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Applications for the teacher's topics (FR-09, FR-10); admitting a student is part of the admission package. */
@RestController
@RequestMapping("/api/teacher/applications")
@RequiredArgsConstructor
class TeacherApplicationController {

    private final TeacherApplicationService teacherApplicationService;
    private final ApplicationService applicationService;

    @GetMapping
    TeacherApplicationsResponse list(@AuthenticationPrincipal CurrentUser teacher,
            @Valid TeacherApplicationQuery query, @Valid PageQuery page) {
        return teacherApplicationService.list(teacher.getId(), query, page);
    }

    @PostMapping("/{id}/return")
    ApplicationResponse returnToStudent(@AuthenticationPrincipal CurrentUser teacher, @PathVariable long id,
            @Valid @RequestBody ReturnRequest request) {
        return ApplicationResponse.of(applicationService.returnToStudent(teacher.getId(), id, request.reason()));
    }
}
