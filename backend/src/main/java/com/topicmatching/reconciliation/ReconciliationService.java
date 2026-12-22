package com.topicmatching.reconciliation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compares the counters and states of a batch with the records they stand for. C4 and C10 need the
 * tables of the allocation runs and follow in M5.
 */
@Service
public class ReconciliationService {

    private final Map<String, LongFunction<List<Map<String, Object>>>> checks = new LinkedHashMap<>();

    ReconciliationService(ReconciliationMapper mapper) {
        checks.put("C1", mapper::selectC1);
        checks.put("C2", mapper::selectC2);
        checks.put("C3", mapper::selectC3);
        checks.put("C5", mapper::selectC5);
        checks.put("C6", mapper::selectC6);
        checks.put("C7", mapper::selectC7);
        checks.put("C8", mapper::selectC8);
        checks.put("C9", mapper::selectC9);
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
        List<Violation> violations = new ArrayList<>();
        checks.forEach((check, query) -> query.apply(batchId)
                .forEach(details -> violations.add(new Violation(check, details))));
        return violations;
    }
}
