package com.topicmatching.oplog;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.common.web.PageResult;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class OperationLogService {

    private final OperationLogMapper operationLogMapper;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /** Adds the entry in the transaction of the change, so that neither is stored without the other. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(OperationLog log) {
        saveAll(List.of(log));
    }

    /** Like {@link #save}, with one statement for all entries. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveAll(List<OperationLog> logs) {
        if (!logs.isEmpty()) {
            operationLogMapper.insert(logs.stream()
                    .map(log -> new OperationLogRow(log, json(log.before()), json(log.after()))).toList(),
                    clock.instant());
        }
    }

    /** In the order in which the changes were made. */
    @Transactional(readOnly = true)
    PageResult<OperationLogResponse> list(OperationLogQuery query, PageQuery page) {
        if (query.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "须指定批次、学号或题目");
        }
        return new PageResult<>(operationLogMapper.selectPage(query, page), operationLogMapper.count(query))
                .map(this::response);
    }

    private OperationLogResponse response(OperationLogEntry entry) {
        return new OperationLogResponse(entry.getId(), entry.getCreatedAt(), entry.getActor(), entry.getAction(),
                entry.getEntityType(), entry.getEntityId(), entry.getEntityName(), entry.getRoundNo(),
                entry.getStudentNo(), entry.getStudentName(), entry.getTopicId(), entry.getTopicTitle(),
                state(entry.getBeforeState()), state(entry.getAfterState()), entry.getReasonCode(),
                entry.getReason());
    }

    private Map<String, Object> state(String json) {
        return json == null ? null : jsonMapper.readValue(json, new TypeReference<>() { });
    }

    private String json(Map<String, ?> state) {
        return state == null ? null : jsonMapper.writeValueAsString(state);
    }
}
