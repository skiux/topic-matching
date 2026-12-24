package com.topicmatching.person;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.topicmatching.auth.CurrentUser;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;
import com.topicmatching.common.web.ReasonRequest;
import com.topicmatching.person.ParticipantService.AddedParticipant;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The students who take part in a batch (FR-15). */
@RestController
@RequestMapping("/api/admin/batches/{batchId}/participants")
@RequiredArgsConstructor
class AdminParticipantController {

    private final ParticipantService participantService;

    @GetMapping
    PageResult<ParticipantResponse> list(@PathVariable long batchId, ParticipantQuery query, @Valid PageQuery page) {
        return new PageResult<>(
                participantService.list(batchId, query, page).stream().map(ParticipantResponse::of).toList(),
                participantService.count(batchId, query));
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ParticipantImportResponse importStudents(@AuthenticationPrincipal CurrentUser admin, @PathVariable long batchId,
            @RequestParam MultipartFile file) {
        return participantService.saveAll(batchId, file, admin.getId());
    }

    /** Answers with 200 instead of 201 if nothing has been added (SRS 9.3, item 3). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "同一管理员已加入这名学生，没有变化", useReturnTypeSchema = true)
    ResponseEntity<ParticipantResponse> add(@AuthenticationPrincipal CurrentUser admin, @PathVariable long batchId,
            @Valid @RequestBody AddParticipantRequest request) {
        AddedParticipant result = participantService.save(batchId, request.studentNo().strip(), request.reason(),
                admin.getId());
        return ResponseEntity.status(result.added() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ParticipantResponse.of(result.participant()));
    }

    @PostMapping("/{studentId}/correct-major")
    ParticipantResponse correctMajor(@AuthenticationPrincipal CurrentUser admin, @PathVariable long batchId,
            @PathVariable long studentId, @Valid @RequestBody CorrectMajorRequest request) {
        return ParticipantResponse.of(participantService.updateMajor(batchId, studentId, request.majorId(),
                request.reason(), admin.getId()));
    }

    @PostMapping("/{studentId}/exclude")
    ParticipantResponse exclude(@AuthenticationPrincipal CurrentUser admin, @PathVariable long batchId,
            @PathVariable long studentId, @Valid @RequestBody ReasonRequest request) {
        return ParticipantResponse.of(
                participantService.exclude(batchId, studentId, request.reason(), admin.getId()));
    }

    @PostMapping("/{studentId}/readmit")
    ParticipantResponse readmit(@AuthenticationPrincipal CurrentUser admin, @PathVariable long batchId,
            @PathVariable long studentId, @Valid @RequestBody ReasonRequest request) {
        return ParticipantResponse.of(
                participantService.readmit(batchId, studentId, request.reason(), admin.getId()));
    }

    @DeleteMapping("/{studentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal CurrentUser admin, @PathVariable long batchId,
            @PathVariable long studentId) {
        participantService.remove(batchId, studentId, admin.getId());
    }
}
