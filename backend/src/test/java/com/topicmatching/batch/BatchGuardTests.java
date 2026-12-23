package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CompletableFuture;
import java.util.function.LongFunction;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

@SpringBootTest
class BatchGuardTests {

    @Autowired
    private BatchGuard batchGuard;

    @Autowired
    private BatchMapper batchMapper;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private TestData testData;

    private long batchId;

    @BeforeEach
    void createBatch() {
        databaseCleaner.clean();
        batchId = testData.batch();
    }

    @Test
    @DisplayName("共享锁之间不互斥；排他锁与其他锁互斥")
    void sharedLocksAreCompatible() {
        assertThat(othersCanLockWhileHolding(batchGuard::lockShared, "FOR SHARE")).isTrue();
        assertThat(othersCanLockWhileHolding(batchGuard::lockShared, "FOR UPDATE")).isFalse();
        assertThat(othersCanLockWhileHolding(batchGuard::lockExclusive, "FOR SHARE")).isFalse();
    }

    @Test
    @DisplayName("批次不存在：NOT_FOUND；批次已结束：STAGE_CLOSED")
    void rejectsUnknownAndClosedBatches() {
        assertRejected(batchGuard::lockShared, batchId + 1, ErrorCode.NOT_FOUND);

        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");
        assertRejected(batchGuard::lockShared, batchId, ErrorCode.STAGE_CLOSED);
        assertRejected(batchGuard::lockExclusive, batchId, ErrorCode.STAGE_CLOSED);
    }

    @Test
    @DisplayName("只能在事务内加锁")
    void needsATransaction() {
        assertThatThrownBy(() -> batchGuard.lockShared(batchId)).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @DisplayName("同一事务内重复查询：读到其他事务刚提交的修改，不是缓存的对象")
    void repeatedQueriesReadThePresentState() {
        transaction.executeWithoutResult(status -> {
            assertThat(batchMapper.selectAll()).extracting(Batch::getName).containsExactly("批次");
            CompletableFuture.runAsync(() -> jdbcTemplate.update("UPDATE selection_batch SET name = '新名称'")).join();
            assertThat(batchMapper.selectAll()).extracting(Batch::getName).containsExactly("新名称");
        });
    }

    private boolean othersCanLockWhileHolding(LongFunction<Batch> lock, String otherLock) {
        return transaction.execute(status -> {
            lock.apply(batchId);
            return CompletableFuture.supplyAsync(() -> {
                try {
                    jdbcTemplate.queryForList("SELECT id FROM selection_batch " + otherLock + " NOWAIT");
                    return true;
                } catch (RuntimeException e) {
                    assertThat(e).rootCause().hasMessageContaining("NOWAIT");
                    return false;
                }
            }).join();
        });
    }

    private void assertRejected(LongFunction<Batch> lock, long id, ErrorCode code) {
        assertThatThrownBy(() -> transaction.execute(status -> lock.apply(id)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }
}
