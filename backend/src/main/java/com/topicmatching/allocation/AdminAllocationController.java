package com.topicmatching.allocation;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.common.web.ReasonRequest;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The administrator freezes the allocation round, looks at the plan and commits it or gives it up (FR-05). */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class AdminAllocationController {

    private final AllocationService allocationService;
    private final AllocationOverviewService allocationOverviewService;

    @GetMapping("/rounds/{id}/allocation")
    AllocationOverviewResponse getOverview(@PathVariable long id) {
        return allocationOverviewService.get(id);
    }

    @PostMapping("/rounds/{id}/allocation/freeze")
    AllocationRunResponse freeze(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id,
            @Valid @RequestBody FreezeRequest request) {
        AllocationRun run = allocationService.freeze(id, request.confirmationReason(), admin.getId());
        return allocationOverviewService.getRun(run.getId());
    }

    @PostMapping("/rounds/{id}/allocation/commit")
    AllocationRunResponse commit(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id,
            @Valid @RequestBody CommitRequest request) {
        allocationService.commit(id, request.runId(), admin.getId());
        return allocationOverviewService.getRun(request.runId());
    }

    @PostMapping("/allocation-runs/{id}/void")
    AllocationRunResponse voidPlan(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id,
            @Valid @RequestBody ReasonRequest request) {
        allocationService.voidPlan(id, request.reason(), admin.getId());
        return allocationOverviewService.getRun(id);
    }

    @GetMapping("/allocation-runs/{id}")
    AllocationRunResponse getRun(@PathVariable long id) {
        return allocationOverviewService.getRun(id);
    }

    @GetMapping("/allocation-runs/{id}/details")
    PageResult<AllocationDetailResponse> listDetails(@PathVariable long id, AllocationDetailQuery query,
            @Valid PageQuery page) {
        return allocationOverviewService.listDetails(id, query, page);
    }

    @GetMapping("/allocation-runs/{id}/verification")
    AllocationVerificationResponse verify(@PathVariable long id) {
        return allocationOverviewService.verify(id);
    }

    @GetMapping("/allocation-runs/{id}/export")
    AllocationExportResponse export(@PathVariable long id) {
        return allocationOverviewService.export(id);
    }
}
