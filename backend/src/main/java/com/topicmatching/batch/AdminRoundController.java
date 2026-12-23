package com.topicmatching.batch;

import org.jspecify.annotations.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.web.PageQuery;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Moves a batch from stage to stage and shows how its rounds are going (FR-04). */
@RestController
@RequestMapping("/api/admin/rounds")
@RequiredArgsConstructor
class AdminRoundController {

    private final AdvanceService advanceService;
    private final RoundStatisticsService roundStatisticsService;

    @GetMapping("/{id}/statistics")
    RoundStatisticsResponse getStatistics(@PathVariable long id,
            @RequestParam(required = false) @Nullable String keyword, @Valid PageQuery page) {
        return roundStatisticsService.get(id, keyword, page);
    }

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
