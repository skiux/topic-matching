package com.topicmatching.quota;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Teacher quotas, topic capacities, major quotas and application limits (FR-02). */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class AdminQuotaController {

    private final TeacherQuotaService teacherQuotaService;
    private final QuotaService quotaService;
    private final ApplicationLimitService applicationLimitService;
    private final QuotaOverviewService quotaOverviewService;

    @GetMapping("/batches/{id}/teacher-quotas")
    PageResult<TeacherQuotaResponse> listTeacherQuotas(@PathVariable long id,
            @RequestParam(required = false) @Nullable String keyword, @Valid PageQuery page) {
        return quotaOverviewService.listTeachers(id, keyword, page);
    }

    @PutMapping("/batches/{id}/teacher-quotas")
    List<TeacherQuotaResponse> updateTeacherQuotas(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody UpdateTeacherQuotasRequest request) {
        teacherQuotaService.updateAll(id, request.quotas(), user.getId());
        return quotaOverviewService.listTeachers(id,
                request.quotas().stream().map(TeacherCapacity::teacherId).toList());
    }

    @GetMapping("/batches/{id}/quota-statistics")
    QuotaStatisticsResponse getStatistics(@PathVariable long id) {
        return quotaOverviewService.getStatistics(id);
    }

    @GetMapping("/topics/{id}/quotas")
    TopicQuotasResponse getTopicQuotas(@PathVariable long id) {
        return quotaOverviewService.getTopic(id);
    }

    @PutMapping("/topics/{id}/capacity")
    TopicQuotasResponse updateCapacity(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody UpdateCapacityRequest request) {
        quotaService.updateTopicCapacity(id, request.capacity(), user.getId());
        return quotaOverviewService.getTopic(id);
    }

    @PutMapping("/topics/{id}/major-quotas")
    TopicQuotasResponse updateMajorQuotas(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody UpdateMajorQuotasRequest request) {
        quotaService.updateOverrides(id, request.overrides(), request.reason(), user.getId());
        return quotaOverviewService.getTopic(id);
    }

    @PutMapping("/rounds/{id}/topic-limits")
    List<TopicLimitResponse> updateTopicLimits(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody UpdateTopicLimitsRequest request) {
        applicationLimitService.updateLimits(id, request.limits(), user.getId());
        return applicationLimitService.listLimits(id, request.limits().stream().map(TopicLimit::topicId).toList());
    }
}
