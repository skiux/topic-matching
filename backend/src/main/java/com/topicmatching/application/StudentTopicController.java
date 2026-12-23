package com.topicmatching.application;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.web.PageQuery;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The published topics that are open to the student's major. */
@RestController
@RequestMapping("/api/student/topics")
@RequiredArgsConstructor
class StudentTopicController {

    private final StudentSelectionService studentSelectionService;

    @GetMapping
    StudentTopicsResponse list(@AuthenticationPrincipal CurrentUser user, @Valid StudentTopicQuery query,
            @Valid PageQuery page) {
        return studentSelectionService.listTopics(user.getId(), query, page);
    }

    @GetMapping("/{id}")
    StudentTopicDetailResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return studentSelectionService.getTopic(user.getId(), id);
    }
}
