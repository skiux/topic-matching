package com.topicmatching.allocation;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import lombok.RequiredArgsConstructor;

/** The student's own result of the allocation (FR-05). */
@RestController
@RequestMapping("/api/student/allocation-result")
@RequiredArgsConstructor
class StudentAllocationController {

    private final AllocationOverviewService allocationOverviewService;

    @GetMapping
    StudentAllocationResultResponse get(@AuthenticationPrincipal CurrentUser student, @RequestParam long batchId) {
        return allocationOverviewService.getForStudent(student.getId(), batchId);
    }
}
