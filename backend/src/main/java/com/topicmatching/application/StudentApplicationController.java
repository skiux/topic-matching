package com.topicmatching.application;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The student's own applications. */
@RestController
@RequestMapping("/api/student/applications")
@RequiredArgsConstructor
class StudentApplicationController {

    private final ApplicationService applicationService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApplicationResponse submit(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody SubmitRequest request) {
        return ApplicationResponse.of(
                applicationService.save(user.getId(), request.roundId(), request.topicId(), request.applyReason()));
    }
}
