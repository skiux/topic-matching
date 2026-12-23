package com.topicmatching.publication;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import lombok.RequiredArgsConstructor;

/** Administrators publish results; all participants and teachers of the batch can read them. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class PublicationController {

    private final PublicationService publicationService;

    @PostMapping("/admin/rounds/{id}/publications")
    PublicationResponse publish(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        return publicationService.saveForRound(id, admin.getId());
    }

    @PostMapping("/admin/batches/{id}/publications")
    PublicationResponse publishFinal(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        return publicationService.saveFinal(id, admin.getId());
    }

    @GetMapping("/publications")
    List<PublicationSummaryResponse> list(@AuthenticationPrincipal CurrentUser user, @RequestParam long batchId) {
        return publicationService.list(batchId, user.getId(), user.getRole());
    }

    @GetMapping("/publications/{id}")
    PublicationResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return publicationService.get(id, user.getId(), user.getRole());
    }
}
