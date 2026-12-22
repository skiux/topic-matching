# 并发测试报告

> 依据：NFR-02；`docs/design/concurrency.md` 第 4 节；需求规格 §11.3
> 用例：`SelectionRaceTests`（标签 `concurrency`）。重复执行：`./mvnw test -Dgroups=concurrency -Dconcurrency.repetitions=50`

## 1. 环境

| 项目 | 内容 |
| --- | --- |
| 日期 | 2026-12-22 |
| 机器 | Apple M1 Pro（10 核），32 GB，macOS 27.0.1 |
| 数据库 | MySQL 8.4.13（Homebrew，本机），READ COMMITTED，锁等待超时 5 秒 |
| 运行时 | Temurin 17，连接池 10 个连接 |

每轮重新建数据，各请求用一个线程，由 CyclicBarrier 同时放行；每轮结束后对全部批次执行核对 SQL（C1–C3、C5–C9、C11–C14）。

## 2. 结果

每个用例连续 50 轮，共 350 轮，没有失败。期间 `information_schema.INNODB_METRICS` 的 lock_deadlocks 和 lock_timeouts 没有增加。

| 用例 | 场景 | 结果 |
| --- | --- | --- |
| AC-05 | 两名学生同时提交某题的第 6 个选报名额 | 每轮恰好 1 个成功，另一个 APPLICATION_LIMIT_REACHED |
| AC-38 | 学生已有 K − 1 个有效志愿时同时提交两题 | 每轮恰好 1 个成功，另一个 PREFERENCE_LIMIT_REACHED |
| AC-09 | 8 个线程争抢题目的最后一个名额 | 每轮恰好 1 个成功，其余 TOPIC_QUOTA_EXHAUSTED；只新增一条录取和一条流水 |
| AC-10 | 两名教师同时录取同一学生 | 每轮恰好 1 个成功，另一个 STUDENT_ALREADY_ADMITTED，另一条申请取消 |
| AC-37 | 撤回，同时推进到 PROCESSING_1 并录取 | 撤回先完成 36 轮，推进先完成 14 轮 |
| AC-40 | 调低容量，同时人工指派到最后一个名额 | 指派先完成 35 轮，调减先完成 15 轮 |
| BR-07 | 同时调增同一教师的两道题目，容量之和只够一道 | 每轮恰好 1 个成功，另一个 QUOTA_SUM_EXCEEDED |

AC-37 和 AC-40 允许两种结果，两种都要出现才算测到了竞争。最初的写法里总是同一方先完成，后来给其中一方加了 0–3 毫秒的随机延迟。

## 3. 反向验证

逐一去掉一处锁或条件，每个用例重复 20 轮，确认测试能发现：

| 去掉的内容 | 失败的用例 |
| --- | --- |
| `batch_student` 的 `FOR UPDATE` | AC-38：20/20 |
| 选报计数更新的条件 `active_count < application_limit` | AC-05：20/20 |
| 题目占用更新的条件 `occupied + 1 <= capacity` | AC-09：20/20；AC-40：5/20 |
| 批次行的 `FOR SHARE` | AC-37：6/20 |
| `teacher_quota` 的 `FOR UPDATE` | BR-07：20/20 |

- 去掉计数条件后仍不会写入超额数据：CHECK 约束会拒绝，但返回的是 500，不是规定的错误码。
- 去掉 `topic` 行的 `FOR UPDATE`，没有用例失败：改容量的事务已先锁教师名额行，录取也要更新这一行，两者在那里已经串行。这把锁保留，用来保证全局加锁顺序和配额覆盖时的互斥。
