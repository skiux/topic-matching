package com.topicmatching.admission;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import lombok.RequiredArgsConstructor;

/** The student's own admissions (FR-13). */
@RestController
@RequestMapping("/api/student/admissions")
@RequiredArgsConstructor
class StudentAdmissionController {

    private final AdmissionOverviewService admissionOverviewService;
    private final AdmissionService admissionService;

    @GetMapping
    List<StudentAdmissionResponse> list(@AuthenticationPrincipal CurrentUser student, @RequestParam long batchId) {
        return admissionOverviewService.listForStudent(student.getId(), batchId);
    }

    @PostMapping("/{id}/confirm")
    AdmissionResponse confirm(@AuthenticationPrincipal CurrentUser student, @PathVariable long id) {
        return AdmissionResponse.of(admissionService.confirm(student.getId(), id));
    }

    @PostMapping("/{id}/decline")
    AdmissionResponse decline(@AuthenticationPrincipal CurrentUser student, @PathVariable long id) {
        return AdmissionResponse.of(admissionService.decline(student.getId(), id));
    }
}
