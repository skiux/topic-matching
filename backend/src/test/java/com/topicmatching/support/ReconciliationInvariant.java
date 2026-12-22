package com.topicmatching.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.topicmatching.reconciliation.ReconciliationService;

import lombok.RequiredArgsConstructor;

/** All batches reconcile; runs after every round of a {@link ConcurrentTest}. */
@Component
@RequiredArgsConstructor
public class ReconciliationInvariant implements InvariantCheck {

    private final ReconciliationService reconciliationService;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void verify() {
        for (Long batchId : jdbcTemplate.queryForList("SELECT id FROM selection_batch", Long.class)) {
            assertThat(reconciliationService.listViolations(batchId)).isEmpty();
        }
    }
}
