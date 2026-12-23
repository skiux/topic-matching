# 并发与事务设计

> 状态：初版（2026-12-20）。取代需求文档 v1.2 §8.5，内容来自评审意见第 6 节，按 ADR 0004 和决策记录 0008、0010、0011、0013 更新。M2 中细化并用并发测试验证。
> 依据：需求规格 §5、NFR-02；ADR 0004。

## 1. 守护行与全局加锁顺序

原则：每条不变量指定一行作为守护行。修改相关数据的事务先锁守护行，依据它做的判断都在锁内完成。

下面的顺序只增加层级，不改变明确需求中“教师 → 题目 → 专业配额”的相对顺序（需求文档 v1.2 §8.5）。各操作可以跳过不需要的层级，但不得逆序；同层多行按主键升序加锁。

1. `selection_batch` 行：普通业务写取共享锁（`FOR SHARE`）；结算、推进、调剂冻结与提交、撤题等批量操作取排他锁（`FOR UPDATE`）。持有共享锁的事务不得再更新批次行；批量操作一开始就取排他锁，不能先取共享锁再升级，否则两个事务会互相死锁。
2. `batch_student` 行（`FOR UPDATE`）：守护该生的志愿集合、个人上限 K、有效录取和匹配状态。
3. `teacher_quota` 行。
4. `topic` 行。
5. `topic_major_quota` 行（同一题目的多个专业按 major_id 升序）。
6. `round_topic_limit` 行（多个题目按 topic_id 升序）。
7. `application`：条件更新 `WHERE id = ? AND status = ?`，校验影响行数为 1。
8. `admission`：INSERT（唯一键兜底）或条件更新。
9. `operation_log`：追加。

把第 1 步封装为每个写事务的第一条语句（例如 `BatchGuard.lockShared(batchId)`），避免遗漏。

## 2. 各写操作的步骤

步骤按执行顺序排列，加锁顺序见第 1 节。同一请求有多项条件不满足时，错误码按 `docs/design/state-machines.md` 第 1.5 节的层次报告，下表的校验顺序与之一致。

| 操作 | 步骤 |
| --- | --- |
| 提交志愿 | ① 共享，校验阶段与时间窗 → ② 校验在批次内、未被排除、未匹配 → 在 ② 的锁内查询该生本轮对该题的记录（已有 SUBMITTED：DUPLICATE_APPLICATION）→ 校验面向专业、不在不能重报的集合中、本轮有效志愿数小于上限（在 ② 的锁内统计，见 `docs/design/database.md` 第 3 节）→ ⑥ 条件更新 active_count + 1（影响行数为 0：APPLICATION_LIMIT_REACHED）→ 不加锁读取题目余量和该生专业在该题的余量，为 0 时抛出 TOPIC_QUOTA_EXHAUSTED 或 MAJOR_QUOTA_EXHAUSTED，⑥ 的更新随事务回滚；录取时由统一录取服务在 ③④⑤ 的锁内复查 → ⑦ INSERT，或 WITHDRAWN → SUBMITTED → ⑨ |
| 撤回志愿、教师退回 | ① 共享 → ② → ⑥ 计数 − 1 → ⑦ SUBMITTED → WITHDRAWN 或 RETURNED → ⑨ |
| 教师录取 | ① 共享 → ② → ③④⑤ 条件更新 occupied + 1（`WHERE occupied + 1 <= capacity`，影响行数为 0 表示该层已满；三层都执行后，按题目、专业、教师的顺序报告，已加的计数随事务回滚）→ ⑥ 扣减该生其余志愿的计数 → ⑦ 本申请 SUBMITTED → ADMITTED，其余 SUBMITTED → CANCELLED（STUDENT_ADMITTED）→ ⑧ INSERT PENDING（保存 teacher、topic、major 快照）→ 更新 match_status → ⑨ |
| 学生确认 | ① 共享 → ② → ⑦ ADMITTED → CONFIRMED → ⑧ PENDING → EFFECTIVE → ⑨（不触碰名额行） |
| 拒绝、解除 | ① 共享 → ② → ③④⑤ 计数 − 1（按录取行上保存的 id）→ 拒绝或解除 PENDING 时 ⑥ active_count − 1、⑦ ADMITTED → CANCELLED；解除 EFFECTIVE 时志愿保持 CONFIRMED，不触碰 ⑥⑦ → ⑧ 条件更新 → 更新 match_status → ⑨ |
| 改容量、覆盖配额 | ① 共享 → ③（只在改容量时）→ ④ → ⑤（只在题目已通过时）→ 调减时校验没有进行中的轮次（STAGE_CLOSED）→ 校验 BR-15（各层 ≥ 已占用）和 BR-07（容量之和 ≤ 教师名额）→ 更新 → ⑨ |
| 批量设置教师名额 | ① 共享 → ③ 按 teacher_id 升序逐行加锁，还没有名额的用 `INSERT IGNORE` 插入一行再加锁：两人同时首次设置时，后到的等待先到的提交，再修改同一行 → 校验同上 → 更新 → ⑨ |
| 批量设置选报上限 | ① 共享 → ④（轮次开始前作为这些题目限额的守护行）→ 校验轮次未开始（STAGE_CLOSED）、题目已通过 → ⑥ 按 topic_id 升序插入或更新 → ⑨。轮次在排他锁下开始，所以共享锁内的判断不会过期 |
| 教师提交、修改、撤下题目，管理员审核通过 | ① 共享 → ③（该教师的名额行，作为 BR-07 合计的守护行）→ ④ → 修改和撤下时校验题目已占用为 0 → 校验 BR-07（同一教师名下有效题目的容量之和 ≤ 教师名额；草稿、已退回的题目修改时和撤下时不校验）→ 更新题目；审核通过时按 `docs/design/database.md` 第 4 节生成或更新该题的配额与限额行→ ⑨。同一教师的两个并发请求在 ③ 上串行，不会都通过合计校验 |
| 人工指派、预分配 | ① 共享 → ② → ③④⑤ 条件更新 occupied + 1（同教师录取）→ ⑧ INSERT EFFECTIVE（保存 teacher、topic、major 快照）→ 更新 match_status → ⑨。这两类学生（MANUAL；第一轮填报开始前的 UNMATCHED）没有 SUBMITTED 的志愿，不触碰 ⑥⑦。预分配在 ④ 的锁内再读一次题目：教师此时仍可以修改题目，修改只取共享锁 |
| 标记或取消 EXCLUDED | ① 共享 → ② → ⑥（该生 SUBMITTED 志愿涉及的题目）→ ⑦ SUBMITTED → CANCELLED（STUDENT_EXCLUDED）→ 更新 match_status → ⑨ |
| 修改轮次配置、启动批次 | ① 排他 → 校验 → 更新轮次、时间窗和 ⑥ 的限额行 → ⑨。提交志愿在共享锁下读取 K 和选报上限，所以修改须取排他锁 |
| 管理员撤题 | ① 排他 → 校验题目已占用为 0 → 逐条处理题目上 SUBMITTED 的志愿：⑥ 计数 − 1 → ⑦ SUBMITTED → CANCELLED（TOPIC_WITHDRAWN）→ ⑨ → 更新题目 → ⑨。只取共享锁不够：正在提交的志愿看不到撤题，撤题也看不到尚未提交的志愿 |
| 推进到第一轮填报 | ① 排他 → 比较预期阶段 → 核对 → 撤下未通过的题目 → 写入 `batch_major_count` → 重算配额 → 供需检查 → 更新时间窗和轮次 → ⑨。检查在写入之后进行，不通过时整个事务回滚。只取共享锁不够：同时新增的题目会以草稿状态留在已发布的批次中 |
| 结算、推进、调剂冻结与提交 | ① 排他 → 在同一事务内完成全部处理。此时其他写事务都在 ① 上等待，事务内部的加锁顺序不会引起死锁。逐条处理志愿和录取：1000 名学生的批次中，退回 1000 条申请约 0.9 秒，取消 1000 条录取约 1.9 秒（2026-12-23 测得），短于锁等待超时。调剂池 1000 人、调剂志愿 3000 条时，冻结约 0.3 秒，提交约 2.7 秒 |
| 导入、补充、更正或删除参与学生 | ① 排他 → 校验 → 写入 `batch_student` → 第一轮填报开始前，重算本批次全部已通过题目的计算配额，有效配额低于已占用时整体回滚 → ⑨。名单变化影响所有题目的配额，所以取排他锁，不再单独锁 ②④⑤；导入 1000 人、重算 300 道题（1200 行配额）约 1 秒（2026-12-22 测得） |
| 导入学生、教师 | 不属于任何批次，不取 ①；校验 → 插入 `sys_user` → 插入或更新 `student`、`teacher` → ⑨。不加锁，由用户名的唯一键兜底：两次导入同时新建同一人时，后提交的一方遇到唯一键冲突，整个事务重试，此时该人已存在，按更新处理 |
| 重置密码、停用账号 | 不属于任何批次，不取 ①；按 id 升序锁 `sys_user` 行 → 更新 → ⑨。停用时同时锁操作者本人的行，并校验其仍为启用：两名管理员同时停用对方时只有一个成功，总有一名管理员可用 |

## 3. 事务实现要点

- 业务写事务使用 READ COMMITTED（ADR 0004）。导出、统计等需要一致快照的只读事务使用 REPEATABLE READ。
- 多名学生竞争的名额和限额（教师、题目、专业名额，题目选报上限）用守护行上的计数器判断，不用范围 `COUNT ... FOR UPDATE`。学生本人的志愿数上限在该生的 ② 锁内用普通查询统计：修改该生志愿的事务都先持有这把锁或批次排他锁（决策 0019 第 19 条）。
- 唯一键冲突（1062）、CHECK 违反（3819）、锁等待超时（1205）都只回滚当前语句。不要在 `@Transactional` 方法内捕获这些异常后正常返回，异常必须传出事务边界。
- 业务异常继承 RuntimeException；不在同一个类内部调用事务方法；事务方法不能是 private。
- 死锁（1213）和锁等待超时按整个事务重试，重试放在事务边界之外，最多 3 次；`innodb_lock_wait_timeout` 为 5 秒。
- 由 Controller 调用的写方法标注 `@WriteTransaction`（`common/transaction`），它包含事务和上一条的重试；第一条语句是 `BatchGuard` 的加锁。在其他 Service 的事务内被调用的方法用 `@Transactional(propagation = MANDATORY)`，不能单独运行。写方法嵌套时只有最外层重试：死锁已经回滚了整个事务，在内层重试会丢掉外层先前的修改。
- MyBatis 的一级缓存设为语句级（`local-cache-scope: statement`）。默认的会话级缓存会让同一事务内重复的查询返回第一次读到的对象：加锁前读过一次，加锁后再读仍是旧状态。
- 批量事务中调用 REQUIRED 传播的子服务时，子服务抛出的异常会把整个事务标记为 rollback-only，外层捕获后继续执行，提交时会抛 UnexpectedRollbackException。调剂提交应先在锁内完成全部校验再写入，任何一条失败就整批回滚。
- CI 和生产开启 `innodb_print_all_deadlocks`。统计死锁和锁等待超时次数时，用 `information_schema.INNODB_METRICS` 中 lock_deadlocks、lock_timeouts 两个计数器的差值。

## 4. 测试

- 并发测试使用真实 MySQL（ADR 0005）。竞争用例用 CountDownLatch 或 CyclicBarrier 让线程同时起跑，重复执行；测试类不加 `@Transactional`；每轮结束后执行核对 SQL（`docs/design/database.md` 第 5 节）。
- 工具在 `backend/src/test/java/com/topicmatching/support/`：`Race` 让一组任务同时起跑并收集各自的结果或异常；`@ConcurrentTest` 标记并发用例，按 `-Dconcurrency.repetitions` 重复，每轮结束后执行全部 `InvariantCheck`；`DatabaseCleaner` 清空测试库。
- 做一次反向验证：去掉 `FOR UPDATE` 后，用例应当失败。
- 重复次数：本地 20–50 次起步，里程碑验收前 50–100 次（评审意见第 9 节）。
