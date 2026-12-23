package com.topicmatching.batch;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Moves a batch from stage to stage (FR-04). */
@RestController
@RequestMapping("/api/admin/rounds")
@RequiredArgsConstructor
class AdminRoundController {

    private final AdvanceService advanceService;

    @GetMapping("/{id}/advance-preview")
    AdvancePreviewResponse preview(@PathVariable long id) {
        return advanceService.getPreview(id);
    }

    @PostMapping("/{id}/advance")
    BatchDetailsResponse advance(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id,
            @Valid @RequestBody AdvanceRequest request) {
        return BatchDetailsResponse.of(advanceService.advance(id, request.currentStage(),
                request.confirmationReason(), admin.getId()));
    }
}
