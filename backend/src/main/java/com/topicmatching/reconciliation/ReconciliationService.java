package com.topicmatching.reconciliation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;

import lombok.extern.slf4j.Slf4j;

/** Compares the counters and states of a batch with the records they stand for. */
@Slf4j
@Service
public class ReconciliationService {

    private final Map<String, LongFunction<List<Map<String, Object>>>> checks = new LinkedHashMap<>();

    ReconciliationService(ReconciliationMapper mapper) {
        checks.put("C1", mapper::selectC1);
        checks.put("C2", mapper::selectC2);
        checks.put("C3", mapper::selectC3);
        checks.put("C4", mapper::selectC4);
        checks.put("C5", mapper::selectC5);
        checks.put("C6", mapper::selectC6);
        checks.put("C7", mapper::selectC7);
        checks.put("C8", mapper::selectC8);
        checks.put("C9", mapper::selectC9);
        checks.put("C10", mapper::selectC10);
        checks.put("C11", mapper::selectC11);
        checks.put("C12", mapper::selectC12);
        checks.put("C13", mapper::selectC13);
        checks.put("C14", mapper::selectC14);
    }

    /**
     * Returns all violations of a batch. The queries do not share a snapshot, so writes to the batch
     * must be locked out or finished.
     */
    @Transactional(readOnly = true)
    public List<Violation> listViolations(long batchId) {
        return findViolations(batchId);
    }

    /**
     * Refuses to go on with inconsistent data (decision 0011, item 5). Call it while the batch is locked
     * exclusively.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireConsistent(long batchId) {
        List<Violation> violations = findViolations(batchId);
        if (!violations.isEmpty()) {
            log.error("Batch {} breaks invariants: {}", batchId, violations);
            throw new BusinessException(ErrorCode.RECONCILIATION_FAILED, "数据核对不一致，不能继续，请联系系统维护人员",
                    violations.stream().map(violation -> new ErrorItem(null,
                            "核对项 " + violation.check() + "：" + violation.details())).toList());
        }
    }

    private List<Violation> findViolations(long batchId) {
        List<Violation> violations = new ArrayList<>();
        checks.forEach((check, query) -> query.apply(batchId)
                .forEach(details -> violations.add(new Violation(check, details))));
        return violations;
    }
}
