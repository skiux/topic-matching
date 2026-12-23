package com.topicmatching.oplog;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The history of a batch, a student or a topic, for administrators only (BR-14). */
@RestController
@RequestMapping("/api/admin/operation-logs")
@RequiredArgsConstructor
class OperationLogController {

    private final OperationLogService operationLogService;

    @GetMapping
    PageResult<OperationLogResponse> list(OperationLogQuery query, @Valid PageQuery page) {
        return operationLogService.list(query, page);
    }
}
