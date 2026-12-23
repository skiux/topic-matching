package com.topicmatching.batch;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Configures and starts batches (FR-01). */
@RestController
@RequestMapping("/api/admin/batches")
@RequiredArgsConstructor
class AdminBatchController {

    private final BatchService batchService;
    private final CloseService closeService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    BatchDetailsResponse create(@AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody CreateBatchRequest request) {
        int rounds = request.dualSelectionRoundCount() == null
                ? BatchSchedule.DEFAULT_DUAL_SELECTION_ROUNDS
                : request.dualSelectionRoundCount();
        return BatchDetailsResponse.of(
                batchService.save(request.name(), rounds, request.topicReviewStartAt(), user.getId()));
    }

    @GetMapping("/{id}")
    BatchDetailsResponse get(@PathVariable long id) {
        return BatchDetailsResponse.of(batchService.get(id));
    }

    @PutMapping("/{id}/rounds")
    BatchDetailsResponse updateRounds(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody UpdateRoundsRequest request) {
        return BatchDetailsResponse.of(batchService.updateRounds(id, request.dualSelectionRounds(),
                request.allocationRound(), request.stages(), user.getId()));
    }

    @PostMapping("/{id}/extend-stage")
    BatchDetailsResponse extendStage(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody ExtendStageRequest request) {
        return BatchDetailsResponse.of(batchService.extendStage(id, request.stage(), request.endAt(),
                request.reason(), user.getId()));
    }

    @PostMapping("/{id}/start")
    BatchDetailsResponse start(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return BatchDetailsResponse.of(batchService.start(id, user.getId()));
    }

    @PostMapping("/{id}/close")
    BatchDetailsResponse close(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return BatchDetailsResponse.of(closeService.close(id, user.getId()));
    }
}
