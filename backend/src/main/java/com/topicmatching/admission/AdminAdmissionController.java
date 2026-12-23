package com.topicmatching.admission;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.common.web.ReasonRequest;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The administrator assigns topics by hand and revokes admissions (FR-14). */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class AdminAdmissionController {

    private final AdmissionOverviewService admissionOverviewService;
    private final AdmissionService admissionService;

    @GetMapping("/batches/{batchId}/admissions")
    PageResult<AdminAdmissionResponse> list(@PathVariable long batchId, AdmissionQuery query,
            @Valid PageQuery page) {
        return admissionOverviewService.listForAdmin(batchId, query, page);
    }

    @GetMapping("/batches/{batchId}/participants/{studentId}/assignable-topics")
    PageResult<AssignableTopicResponse> listTopics(@PathVariable long batchId, @PathVariable long studentId,
            @RequestParam(required = false) @Nullable String keyword, @Valid PageQuery page) {
        return admissionOverviewService.listAssignableTopics(batchId, studentId, keyword, page);
    }

    @PostMapping("/batches/{batchId}/manual-assignments")
    @ResponseStatus(HttpStatus.CREATED)
    AdmissionResponse assign(@AuthenticationPrincipal CurrentUser admin, @PathVariable long batchId,
            @Valid @RequestBody AssignRequest request) {
        return AdmissionResponse.of(admissionService.assign(admin.getId(), batchId, request.studentId(),
                request.topicId(), request.reason(), Boolean.TRUE.equals(request.exclusionConfirmed())));
    }

    @PostMapping("/admissions/{id}/revoke")
    AdmissionResponse revoke(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id,
            @Valid @RequestBody ReasonRequest request) {
        return AdmissionResponse.of(admissionService.revoke(admin.getId(), id, request.reason()));
    }
}
