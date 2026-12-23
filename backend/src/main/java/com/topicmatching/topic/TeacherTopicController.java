package com.topicmatching.topic;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The teacher's own topics (FR-08). */
@RestController
@RequestMapping("/api/teacher/topics")
@RequiredArgsConstructor
class TeacherTopicController {

    private final TopicService topicService;

    @GetMapping
    TeacherTopicsResponse list(@AuthenticationPrincipal CurrentUser user, @RequestParam long batchId) {
        return topicService.listOwn(user.getId(), batchId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TopicResponse create(@AuthenticationPrincipal CurrentUser user, @RequestParam long batchId,
            @Valid @RequestBody TopicRequest request) {
        return TopicResponse.of(topicService.save(user.getId(), batchId, request));
    }

    @PutMapping("/{id}")
    TopicResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody TopicRequest request) {
        return TopicResponse.of(topicService.update(user.getId(), id, request));
    }

    @PostMapping("/{id}/submit")
    TopicResponse submit(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return TopicResponse.of(topicService.submit(user.getId(), id));
    }

    @PostMapping("/{id}/withdraw")
    TopicResponse withdraw(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return TopicResponse.of(topicService.withdraw(user.getId(), id));
    }
}
