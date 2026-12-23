package com.topicmatching.person;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/majors")
@RequiredArgsConstructor
class AdminMajorController {

    private final MajorService majorService;

    @GetMapping
    List<MajorResponse> list() {
        return majorService.list().stream().map(MajorResponse::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    MajorResponse save(@Valid @RequestBody SaveMajorRequest request) {
        return MajorResponse.of(majorService.save(request.name().strip()));
    }
}
