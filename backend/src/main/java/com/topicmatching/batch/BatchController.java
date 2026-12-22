package com.topicmatching.batch;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/batches")
@RequiredArgsConstructor
class BatchController {

    private final BatchService batchService;

    @GetMapping
    List<BatchResponse> list() {
        return batchService.list().stream().map(BatchResponse::of).toList();
    }
}
