# 0004 事务隔离级别：READ COMMITTED

- 状态：已接受
- 日期：2026-12-12
- 类型：技术
- 关联：评审意见第 6 节；NFR-02

## 背景

MySQL InnoDB 默认使用 REPEATABLE READ（RR）。在 RR 下，不加锁的普通读看到的是事务开始时的快照，校验就可能基于旧数据；范围加锁还会产生间隙锁，增加死锁。

本项目的不变量包括三层名额、每人唯一的有效录取和选报上限，都由守护行上的计数器和条件 UPDATE 保证（评审意见 6.1、6.2 节），不依赖快照读。

## 决策

1. **连接默认隔离级别**：设为 READ COMMITTED，配置为 `spring.datasource.hikari.transaction-isolation=TRANSACTION_READ_COMMITTED`。
2. **一致快照**：导出、统计等需要一致快照的只读事务，单独声明 `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`。
3. **写事务的写法**：遵守评审意见 6.3 节：
   - 先锁守护行。
   - 用计数器判断，不用范围 `COUNT ... FOR UPDATE`。
   - 条件 UPDATE 要检查影响行数。
   - 1062、3819、1205 等异常不在事务内吞掉。
   - 死锁（1213）和锁等待超时，按整个事务在边界外重试，最多 3 次。
4. **锁等待与死锁日志**：
   - 应用在每个连接上设置会话变量 `innodb_lock_wait_timeout=5`，服务器配置文件中也设为 5。
   - CI 和生产开启 `innodb_print_all_deadlocks`。

## 后果

- 每条语句都读到最新的已提交数据，间隙锁大幅减少。
- 正确性依赖加锁顺序和条件更新，而不是快照。这些约定写进 `docs/design/concurrency.md`（M2）和 PR 自查清单。
- binlog 需要是 ROW 格式（MySQL 8.4 的默认值）。
