package com.topicmatching.topic;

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

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Reviews and withdraws topics (FR-03). */
@RestController
@RequestMapping("/api/admin/topics")
@RequiredArgsConstructor
class AdminTopicController {

    private final TopicService topicService;

    @GetMapping
    PageResult<TopicSummaryResponse> list(@Valid TopicQuery query, @Valid PageQuery page) {
        return new PageResult<>(topicService.list(query, page).stream().map(TopicSummaryResponse::of).toList(),
                topicService.count(query));
    }

    @GetMapping("/{id}")
    AdminTopicResponse get(@PathVariable long id) {
        return AdminTopicResponse.of(topicService.get(id));
    }

    @PostMapping("/{id}/review")
    AdminTopicResponse review(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id,
            @Valid @RequestBody ReviewRequest request) {
        return AdminTopicResponse.of(
                topicService.review(admin.getId(), id, request.decision(), request.comment()));
    }

    @PostMapping("/{id}/withdraw")
    AdminTopicResponse withdraw(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        return AdminTopicResponse.of(topicService.withdrawAsAdmin(admin.getId(), id));
    }
}
