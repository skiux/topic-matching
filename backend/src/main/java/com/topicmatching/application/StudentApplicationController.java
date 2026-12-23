package com.topicmatching.application;

import java.util.List;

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

/** The student's own applications (FR-12). */
@RestController
@RequestMapping("/api/student")
@RequiredArgsConstructor
class StudentApplicationController {

    private final StudentSelectionService studentSelectionService;
    private final ApplicationService applicationService;

    @GetMapping("/applications")
    StudentApplicationsResponse list(@AuthenticationPrincipal CurrentUser user, @RequestParam long batchId) {
        return studentSelectionService.listApplications(user.getId(), batchId);
    }

    @PostMapping("/applications")
    @ResponseStatus(HttpStatus.CREATED)
    ApplicationResponse submit(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody SubmitRequest request) {
        return ApplicationResponse.of(
                applicationService.save(user.getId(), request.roundId(), request.topicId(), request.applyReason()));
    }

    @PostMapping("/applications/{id}/withdraw")
    ApplicationResponse withdraw(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return ApplicationResponse.of(applicationService.withdraw(user.getId(), id));
    }

    @PutMapping("/rounds/{id}/application-order")
    List<ApplicationResponse> updateOrder(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @Valid @RequestBody UpdateOrderRequest request) {
        return applicationService.updateOrder(user.getId(), id, request.applicationIds()).stream()
                .map(ApplicationResponse::of).toList();
    }
}
