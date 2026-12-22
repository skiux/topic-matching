package com.topicmatching.common.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.Race;
import com.topicmatching.support.TestData;

@SpringBootTest
@AutoConfigureMockMvc
@Import({WriteTransactionTests.Outer.class, WriteTransactionTests.Inner.class, WriteTransactionTests.Probe.class})
class WriteTransactionTests {

    @Autowired
    private Outer outer;

    @Autowired
    private Inner inner;

    @Autowired
    private Probe probe;

    @Autowired
    private CapacityMapper capacityMapper;

    @Autowired
    private TransactionTemplate otherTransaction;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private TestData testData;

    private long batchId;
    private long first;
    private long second;

    @BeforeEach
    void createTwoRows() {
        databaseCleaner.clean();
        batchId = testData.batch();
        first = testData.teacher("T001");
        second = testData.teacher("T002");
        testData.teacherQuota(batchId, first, 0);
        testData.teacherQuota(batchId, second, 0);
        outer.attempts().set(0);
        inner.attempts().set(0);
    }

    @Test
    @DisplayName("死锁：失败的事务整体重试，两个事务的修改都恰好生效一次")
    void aDeadlockedTransactionIsRepeatedAsAWhole() throws Exception {
        CyclicBarrier bothHoldOneRow = new CyclicBarrier(2);

        List<Race.Outcome<Void>> outcomes = Race.run(List.of(
                increaseBoth(first, second, bothHoldOneRow), increaseBoth(second, first, bothHoldOneRow)));

        assertThat(outcomes).allMatch(Race.Outcome::succeeded);
        assertThat(outer.attempts()).hasValue(3);
        assertThat(capacities()).containsExactly(2, 2);
    }

    @Test
    @DisplayName("锁等待超时：整个事务重试 3 次，仍失败时返回 500 INTERNAL_ERROR，数据不变")
    void aLockWaitTimeoutIsReportedAfterThreeRetries() {
        probe.work = () -> outer.run(() -> {
            capacityMapper.increase(first);
            increaseWithShortTimeout(second);
        });

        MvcTestResult result = otherTransaction.execute(status -> {
            capacityMapper.increase(second);
            return CompletableFuture.supplyAsync(() -> mvc.get().uri("/api/probe")
                    .with(SecurityMockMvcRequestPostProcessors.user("someone")).exchange()).join();
        });

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
        assertThat(outer.attempts()).hasValue(4);
        assertThat(capacities()).containsExactly(0, 1);
    }

    @Test
    @DisplayName("唯一键冲突（1062）和 CHECK 违反（3819）：异常传出事务，先前的修改一起回滚，不重试")
    void constraintViolationsRollBackWithoutARetry() {
        assertThatThrownBy(() -> outer.run(() -> {
            capacityMapper.increase(first);
            testData.teacherQuota(batchId, second, 5);
        })).isInstanceOf(DuplicateKeyException.class);
        assertThatThrownBy(() -> outer.run(() -> {
            capacityMapper.increase(first);
            capacityMapper.occupy(first, 2);
        })).isInstanceOf(DataAccessException.class).hasMessageContaining("ck_teacher_quota_occupied");

        assertThat(outer.attempts()).hasValue(2);
        assertThat(capacities()).containsExactly(0, 0);
    }

    @Test
    @DisplayName("在另一个写事务内调用时，由最外层整体重试，内层不单独重试")
    void onlyTheOutermostTransactionIsRepeated() {
        outer.run(() -> {
            capacityMapper.increase(first);
            inner.run(() -> {
                if (inner.attempts().get() == 1) {
                    throw new CannotAcquireLockException("deadlock");
                }
            });
        });

        assertThat(outer.attempts()).hasValue(2);
        assertThat(inner.attempts()).hasValue(2);
        assertThat(capacities()).containsExactly(1, 0);
    }

    private Callable<Void> increaseBoth(long one, long other, CyclicBarrier bothHoldOneRow) {
        AtomicInteger attempts = new AtomicInteger();
        return () -> {
            outer.run(() -> {
                capacityMapper.increase(one);
                if (attempts.incrementAndGet() == 1) {
                    await(bothHoldOneRow);
                }
                capacityMapper.increase(other);
            });
            return null;
        };
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The connection goes back to the pool, so its timeout is restored. */
    private void increaseWithShortTimeout(long teacherId) {
        jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 1");
        try {
            capacityMapper.increase(teacherId);
        } finally {
            jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 5");
        }
    }

    private List<Integer> capacities() {
        return jdbcTemplate.queryForList("SELECT capacity FROM teacher_quota ORDER BY teacher_id", Integer.class);
    }

    static class Outer {

        private final AtomicInteger attempts = new AtomicInteger();

        @WriteTransaction
        public void run(Runnable work) {
            attempts.incrementAndGet();
            work.run();
        }

        public AtomicInteger attempts() {
            return attempts;
        }
    }

    static class Inner {

        private final AtomicInteger attempts = new AtomicInteger();

        @WriteTransaction
        public void run(Runnable work) {
            attempts.incrementAndGet();
            work.run();
        }

        public AtomicInteger attempts() {
            return attempts;
        }
    }

    @RestController
    static class Probe {

        private Runnable work;

        @GetMapping("/api/probe")
        void run() {
            work.run();
        }
    }

    @Mapper
    interface CapacityMapper {

        @Update("UPDATE teacher_quota SET capacity = capacity + 1 WHERE teacher_id = #{teacherId}")
        int increase(long teacherId);

        @Update("UPDATE teacher_quota SET occupied = #{occupied} WHERE teacher_id = #{teacherId}")
        int occupy(@Param("teacherId") long teacherId, @Param("occupied") int occupied);
    }
}
