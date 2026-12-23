package com.topicmatching.batch;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.auth.CurrentUser;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/batches")
@RequiredArgsConstructor
class BatchController {

    private final BatchService batchService;

    @GetMapping
    List<BatchResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return batchService.list(user.getId(), user.getRole()).stream().map(BatchResponse::of).toList();
    }
}
