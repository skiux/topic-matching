package com.topicmatching.person;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/students")
@RequiredArgsConstructor
class AdminStudentController {

    private final PersonService personService;
    private final MajorService majorService;

    @PostMapping("/{id}/correct-major")
    StudentResponse correctMajor(@AuthenticationPrincipal CurrentUser admin, @PathVariable long id,
            @Valid @RequestBody CorrectMajorRequest request) {
        Student student = personService.updateMajor(id, request.majorId(), request.reason(), admin.getId());
        return StudentResponse.of(student, majorService.get(student.getMajorId()));
    }
}
