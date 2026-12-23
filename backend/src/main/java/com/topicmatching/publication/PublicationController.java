package com.topicmatching.publication;

import java.util.List;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import lombok.RequiredArgsConstructor;

/** Administrators publish and export results; all participants and teachers of the batch can read what is published. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class PublicationController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final PublicationService publicationService;
    private final ExportService exportService;

    @PostMapping("/admin/rounds/{id}/publications")
    PublicationResponse publish(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        return publicationService.saveForRound(id, admin.getId());
    }

    @PostMapping("/admin/batches/{id}/publications")
    PublicationResponse publishFinal(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        return publicationService.saveFinal(id, admin.getId());
    }

    @GetMapping(path = "/admin/batches/{id}/results/export", produces = XLSX)
    ResponseEntity<Resource> export(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id) {
        ContentDisposition file = ContentDisposition.attachment().filename("results-" + id + ".xlsx").build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, file.toString())
                .body(new ByteArrayResource(exportService.export(id, admin.getId())));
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
