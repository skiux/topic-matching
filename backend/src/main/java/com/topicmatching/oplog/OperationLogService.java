package com.topicmatching.oplog;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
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

    private String json(Map<String, ?> state) {
        return state == null ? null : jsonMapper.writeValueAsString(state);
    }
}
