# 调剂设计

> 版本：M0 基线的一部分，随需求规格说明 v2.0 打 tag `req-v2.0`
> 依据：决策 0010（主要）、0009、0006 第 7、8 条、0007 第 8 条、0011 第 3 条、0012、0013 第 4 条、0019 第 2–4、13、14 条；评审意见第 7 节；ADR 0003、0004
> 对应需求：`docs/requirements/srs.md` §7、FR-05、BR-13、BR-17、NFR-05；AC-16 至 AC-21、AC-41 至 AC-43、AC-67
> 编制日期：2026-12-20
> 性质：设计文档。第 2 节的算法规则一经用于金标准测试即固定，之后任何改变输出的修改都要升级算法版本（决策 0010 第 1 条，最晚修订点为 M2 编写金标准测试前）。其余内容为建议设计，可以在 M2、M5 实现时调整，但不得违反决策记录。状态迁移见 `docs/design/state-machines.md` 第 8、9 节，加锁顺序见 `docs/design/concurrency.md`。

## 1. 概览

调剂由一个纯函数和三个事务组成：

| 部分 | 内容 |
| --- | --- |
| 分配算法（纯函数） | 输入为不可变的快照和 seed，输出为洗牌顺序和逐人的结果。不访问数据库、时钟和其他全局状态（第 2 节） |
| 冻结（事务 1） | 读取实时数据，生成快照，调用纯函数算出方案，写入运行记录（PLANNED）和明细（第 5.1 节） |
| 提交（事务 2） | 核对实时数据与快照一致后，按明细逐条经统一录取服务写入录取关系（第 5.3 节） |
| 作废 | 运行记录置为 VOIDED，调剂轮回到 PREF_CLOSED（第 5.5 节） |

预览不是单独的计算：查看 PLANNED 的运行记录和明细即为预览（决策 0010 第 3 条）。离线复现与在线复核使用同一个纯函数（第 6 节）。

代码组织（建议设计）：`allocation` 包内分为快照模型（不可变对象）、规范化序列化、算法实现（每个算法版本一个类，例如 `AllocRsd1`）、冻结与提交服务、复核工具。算法类不依赖 Spring 和 MyBatis，便于单元测试和离线运行。

## 2. 算法 ALLOC-RSD-1

单遍的随机顺序独裁（random serial dictatorship）：按随机顺序逐人处理，先按调剂志愿的顺序尝试，再在合格的题目中等概率抽取（决策 0010 第 1 条，SRS §7.5）。

### 2.1 输入与全序

所有输入在内存中按全序排列，最后一个排序键唯一。不依赖 SQL 的返回顺序，不遍历 HashMap、HashSet，也不依赖 Set.of、Map.of 的迭代顺序（这些顺序随 JVM 启动而变化）。需要按键查找时用 TreeMap 或排好序的列表（评审意见 7.3 节）。

| 输入 | 排序键 |
| --- | --- |
| 调剂池学生 | student_id |
| 调剂志愿 | (student_id, rank, application_id) |
| 题目 | topic_id |
| 题目的面向专业 | major_id |
| 教师 | teacher_id |
| 排除名单 | (student_id, topic_id) |

其中 rank 为志愿记录上保存的志愿序号。调剂志愿在填报结束（推进到 PREF_CLOSED）时规范化为 1..n（决策 0019 第 3 条）；之后到冻结之前仍可能撤题，题目上的调剂志愿随之取消（APP-8），所以冻结时先再规范化一次，使明细中的“志愿序号”与学生在本人志愿列表中看到的一致。算法只使用 rank 的先后顺序，“志愿序号”取该志愿在该生调剂志愿中的位置，从 1 起。

各排序键的唯一性由数据库的主键和唯一键保证，算法不重复检查。

### 2.2 随机数生成器与种子

- 使用 `new java.util.Random(seed)`，每次运行新建一个实例，不在线程间共享。`java.util.Random` 的 Javadoc 规定了具体算法，要求所有 Java 实现使用相同的算法，因此相同 seed 和相同的调用序列在任何 JDK 上都产生相同的结果。
- 只调用 `nextInt(int bound)`，它的算法在 Random 的 Javadoc 中有明确规定。不使用其他取随机数的方法，包括 `nextInt(int origin, int bound)` 和随机数流；也不使用 `Collections.shuffle`、`Math.random`、`ThreadLocalRandom`、`SplittableRandom` 和 `RandomGenerator.getDefault()`。
- seed 为 48 位非负整数：`Random` 只使用 seed 的低 48 位，这个范围也在 JavaScript 的安全整数之内，接口可以直接用数字传递。
- seed 在首次冻结时由服务端生成：`new SecureRandom().nextLong() & 0xFFFF_FFFF_FFFFL`（决策 0010 第 2 条）。

### 2.3 洗牌

自行实现 Fisher–Yates（Durstenfeld 形式）：

```text
order ← 调剂池学生按 student_id 升序排列的副本
for i ← n − 1 down to 1:
    j ← rng.nextInt(i + 1)        // 0 ≤ j ≤ i
    交换 order[i] 和 order[j]
```

n ≤ 1 时不调用随机数。学生在 order 中的位置加 1 即其洗牌序号（sequence_no）。每一步都用 `nextInt(n)` 的写法会产生有偏的排列，第 7.3 节的统计测试用于发现这类错误。

### 2.4 逐人处理

```text
T[teacher]      ← 快照中的教师余量（可变副本）
P[topic]        ← 快照中的题目余量
M[topic][major] ← 快照中该题对各面向专业的配额余量

for seq ← 1..n:
    s ← order[seq − 1]
    misses ← []
    result ← 未定
    prefs ← s 的调剂志愿，按 (rank, application_id) 排列
    for r ← 1..|prefs|:                         // 志愿步骤
        code ← miss(s, prefs[r].topic_id)
        if code 为空:
            result ← ALLOCATION_PREFERENCE（题目 prefs[r].topic_id，志愿序号 r，志愿 ID prefs[r].application_id）
            break
        misses.append((r, code))
    if result 未定:                              // 随机步骤
        C ← [t ∈ 快照题目，按 topic_id 升序 | miss(s, t) 为空]
        if |C| ≥ 1:
            k ← rng.nextInt(|C|)                 // |C| = 1 时同样调用
            result ← ALLOCATION_RANDOM（题目 C[k]，candidate_count = |C|，drawn_index = k）
        else:
            result ← UNASSIGNED（candidate_count = 0，原因 NO_ASSIGNABLE_TOPIC）
    if result 分到题目 t:
        T[teacher(t)] −= 1；P[t] −= 1；M[t][major(s)] −= 1
    输出明细 (seq, s, result, misses)
```

### 2.5 可分配判定与未命中原因

miss(s, t) 实现决策 0009 第 4 条的 assignable 判定：返回空表示可以分配，否则返回第一个不满足的原因。按以下顺序判定，结果因此唯一：

| 顺序 | 条件不满足 | 原因码 |
| --- | --- | --- |
| 1 | t 不在快照的题目中（不属于本批次，或未通过、已撤下） | NOT_ASSIGNABLE |
| 2 | major(s) 不属于 t 的面向专业 | NOT_ASSIGNABLE |
| 3 | (s, t) 在排除名单中 | NOT_ASSIGNABLE |
| 4 | T[teacher(t)] = 0 或 P[t] = 0 | TOPIC_FULL |
| 5 | M[t][major(s)] = 0 | MAJOR_QUOTA_FULL |

- 第 1–3 项是防御性的：调剂志愿在填报时已按面向专业、排除名单和题目状态校验（决策 0009 第 1 条、0019 第 3 条），正常流程下不会出现。
- 教师余量为 0 并入 TOPIC_FULL，与题目列表中“教师名额已满并入题目已录满”的处理一致（决策 0017 第 2 条）。在 BR-07 下，教师余量为 0 时其名下题目的余量也都为 0。
- 未分配的原因只有一种：NO_ASSIGNABLE_TOPIC，表示轮到该生时没有满足 assignable 的题目，不代表全局不可行（SRS §7.5）。

学生端显示的文字（建议设计）：TOPIC_FULL 为“题目已录满”，MAJOR_QUOTA_FULL 为“本专业配额已满”，NOT_ASSIGNABLE 为“不满足调剂条件”，NO_ASSIGNABLE_TOPIC 为“轮到你时没有可分配的题目”。

### 2.6 随机数的调用顺序

1. 先洗牌：n ≥ 2 时调用 n − 1 次 `nextInt`，参数依次为 n, n − 1, …, 2。
2. 再按洗牌顺序逐人处理：只有进入随机步骤、且候选数 ≥ 1 的学生调用一次 `nextInt(候选数)`；志愿命中和未分配的学生不调用。

调用顺序是算法的一部分。在任何位置多调用或少调用一次，都会改变之后所有学生的结果。

### 2.7 版本

- 当前版本为 ALLOC-RSD-1，写入每条运行记录（决策 0010 第 1 条）。
- 以下修改都会改变输出，必须升级版本号：排序键、洗牌写法、可分配判定的条件、随机数的调用时机、随机分布（例如改为按剩余名额加权）、未命中原因的判定顺序、明细字段的取值规则。
- 旧版本的实现保留在代码中，复现时按运行记录上的版本选择实现。不再支持的版本须先确认没有需要复现的运行记录。

## 3. 快照

### 3.1 内容

快照在冻结事务内从实时数据生成（评审意见 7.4 节）。它只含算法需要的 ID 和数字，不含姓名、理由等个人信息和自由文本。

| 部分 | 来源 | 说明 |
| --- | --- | --- |
| students（调剂池） | 冻结时匹配状态为 UNMATCHED 的参与学生 | student_id 和参与名单中的专业快照 major_id |
| preferences（调剂志愿） | 本调剂轮中属于池内学生、状态为 SUBMITTED 的志愿 | application_id、student_id、topic_id、rank |
| topics（题目与余量） | 本批次已通过、未撤下的全部题目，包括余量为 0 的 | topic_id、teacher_id、题目余量（容量 − 已占用）；majors 为面向专业及各自的配额余量（有效配额 − 已占用） |
| teachers（教师余量） | 上述题目所属教师在本批次的名额 | teacher_id、教师余量（名额 − 已占用） |
| exclusions（排除名单） | 池内学生在本批次中 RETURNED（TEACHER）或 CANCELLED（STUDENT_DECLINED）的志愿 | (student_id, topic_id)，去重（决策 0006 第 7 条、0009 第 3 条） |
| rules（规则参数） | 本调剂轮的配置 | preference_limit：调剂志愿个数上限 |

完整快照由三部分组成：algorithm_version、input（上表全部内容，以及 batch_id、round_id）和 seed。

### 3.2 结构示例

为便于阅读，下例加了换行和缩进；实际保存的文本按第 3.3 节的规则不含空白。

```json
{
  "algorithm_version": "ALLOC-RSD-1",
  "input": {
    "batch_id": 1,
    "exclusions": [{"student_id": 1002, "topic_id": 301}],
    "preferences": [
      {"application_id": 9001, "rank": 1, "student_id": 1001, "topic_id": 301},
      {"application_id": 9002, "rank": 2, "student_id": 1001, "topic_id": 302}
    ],
    "round_id": 3,
    "rules": {"preference_limit": 3},
    "students": [
      {"major_id": 11, "student_id": 1001},
      {"major_id": 12, "student_id": 1002}
    ],
    "teachers": [{"remaining": 2, "teacher_id": 501}],
    "topics": [
      {"majors": [{"major_id": 11, "remaining": 1}, {"major_id": 12, "remaining": 1}],
       "remaining": 1, "teacher_id": 501, "topic_id": 301},
      {"majors": [{"major_id": 11, "remaining": 1}],
       "remaining": 1, "teacher_id": 501, "topic_id": 302}
    ]
  },
  "seed": 140737488355327
}
```

实际保存的文本以 `{"algorithm_version":"ALLOC-RSD-1","input":{"batch_id":1,"exclusions":[{"student_id":1002,"topic_id":301}],...` 开头。

### 3.3 规范化 JSON

1. 编码为 UTF-8。快照只含整数、ASCII 字符串、数组和对象，不含 null、布尔值和小数。
2. 对象的键按字符的码点升序排列；每类对象的字段固定，全部输出，不省略。
3. 字符串内部以外不输出空白；分隔符为“,”和“:”；末尾不加换行。
4. 整数用十进制，不带正号、前导零、小数点和指数，取值在 0 到 2^53 − 1 之间；余量、rank 和 preference_limit 不超过 2^31 − 1。
5. 字符串只含可打印的 ASCII 字符，且不含 `"` 和 `\`，原样输出。
6. 数组按第 2.1 节的全序排列；空数组输出 `[]`。

满足这些条件的文本同时是 RFC 8785（JSON Canonicalization Scheme）的规范形式，可以用任一 JCS 实现交叉校验。序列化用专门的代码按固定字段顺序输出，不依赖 Jackson 的配置，避免库升级改变输出；解析可以用 Jackson。

### 3.4 摘要

| 摘要 | 覆盖范围 | 用途 |
| --- | --- | --- |
| input_sha256 | input 对象的规范化文本 | 提交时与实时数据重建的输入比较（第 5.3 节）；重新冻结时判断输入是否变化 |
| snapshot_sha256 | 完整快照的规范化文本，即保存的 snapshot_json 全文，包含 seed 和算法版本 | 防篡改：复核时先校验保存的文本 |

两者都对 UTF-8 字节计算 SHA-256，以 64 位小写十六进制保存（评审意见 7.4 节）。

### 3.5 存储

- 快照全文存入 allocation_run.snapshot_json，类型为 LONGTEXT（utf8mb4）。不用 MySQL 的 JSON 类型：它会重排对象的键、去掉空白，读回的文本与写入时不同，摘要就无法核验（评审意见 7.4 节）。
- 按决策 0016 的数据规模（1000 名学生、300 道题目、每人至多 3 个调剂志愿）估算，快照约 0.4 MB，远小于 MySQL 8.4 默认的 max_allowed_packet（64 MB）。

## 4. 数据结构

字段名和类型为建议设计，DDL 以 `docs/design/database.md` 为准。时间列为 DATETIME(3)，存 UTC（ADR 0003）。

### 4.1 批次上的 seed

- selection_batch.random_seed：BIGINT UNSIGNED，可空。首次冻结前为空。
- 首次冻结时以条件更新写入：`UPDATE selection_batch SET random_seed = ? WHERE id = ? AND random_seed IS NULL`，影响行数须为 1。之后没有任何修改它的接口（决策 0010 第 2 条）。
- 批次上的 seed 是唯一来源；运行记录保存它的拷贝，便于运行记录单独复现。两者不同属于数据错误。

### 4.2 allocation_run

| 字段 | 说明 |
| --- | --- |
| id | 主键 |
| batch_id、round_id | 所属批次和调剂轮 |
| run_no | 本轮第几次冻结，从 1 起，唯一键 (round_id, run_no)。最终公示中的运行次数取本批次的运行记录数（决策 0010 第 6 条、0015 第 3 条） |
| status | PLANNED、COMMITTED、VOIDED |
| algorithm_version | 例如 ALLOC-RSD-1 |
| seed | 批次 seed 的拷贝 |
| snapshot_json | 完整快照的规范化文本，LONGTEXT |
| input_sha256、snapshot_sha256 | CHAR(64) |
| pool_size | 调剂池人数 |
| preference_count、random_count、unassigned_count | 方案中志愿命中、随机分配、未分配的人数 |
| triggered_by、started_at、finished_at | 执行冻结的管理员；冻结事务开始和方案写入完成的时刻 |
| committed_by、committed_at | 提交的管理员和时刻 |
| voided_by、voided_at、void_reason | 作废的管理员、时刻和原因。系统因快照不一致作废时，voided_by 为空，表示 SYSTEM，void_reason 为 ALLOCATION_SNAPSHOT_MISMATCH |
| planned_flag | 生成列：status 为 PLANNED 时为 1，否则为 NULL；唯一键 (round_id, planned_flag) 保证每轮至多一个 PLANNED |
| committed_flag | 生成列：status 为 COMMITTED 时为 1，否则为 NULL；唯一键 (round_id, committed_flag) 保证每轮至多一个 COMMITTED |

状态迁移只用条件更新，例如 `UPDATE allocation_run SET status = 'COMMITTED', ... WHERE id = ? AND status = 'PLANNED'`，并检查影响行数为 1。

### 4.3 allocation_detail

每条运行记录、每名池内学生一行。唯一键 (run_id, student_id) 和 (run_id, sequence_no)。

| 字段 | 说明 |
| --- | --- |
| run_id | 所属运行记录 |
| sequence_no | 洗牌序号，即处理顺序，从 1 起 |
| student_id、major_id | 学生及快照中的专业 |
| match_type | ALLOCATION_PREFERENCE（志愿命中）、ALLOCATION_RANDOM（随机分配）、UNASSIGNED（未分配）。前两个与录取关系的来源取值相同 |
| topic_id、teacher_id | 分到的题目及其教师；UNASSIGNED 时为空 |
| preference_rank | 命中的志愿在该生调剂志愿中的位置，从 1 起；仅 ALLOCATION_PREFERENCE |
| application_id | 命中的调剂志愿；仅 ALLOCATION_PREFERENCE |
| candidate_count | 进入随机步骤时的候选数：ALLOCATION_RANDOM 时 ≥ 1，UNASSIGNED 时为 0，ALLOCATION_PREFERENCE 时为空 |
| drawn_index | `nextInt` 的返回值，从 0 起；仅 ALLOCATION_RANDOM |
| preference_misses | 依次未命中的志愿及原因，格式为“位置:原因码”，以逗号分隔，例如 `1:TOPIC_FULL,2:MAJOR_QUOTA_FULL`；没有则为空串 |
| unmatched_reason_code | UNASSIGNED 时为 NO_ASSIGNABLE_TOPIC，否则为空 |
| admission_id | 提交时回填对应的录取关系；PLANNED、VOIDED 的运行记录为空 |

作废的运行记录及其明细保留，不删除，用于审计和输入差异的比较。

## 5. 事务

冻结、提交、作废都先对批次行取排他锁（`SELECT ... FROM selection_batch WHERE id = ? FOR UPDATE`），在一个事务内完成全部处理。其他业务写事务的第一条语句是对批次行取共享锁，因此在这期间都在批次行上等待，不会与调剂交错（评审意见 6.1、6.2 节；`docs/design/concurrency.md`）。只读查询不受影响。隔离级别为 READ COMMITTED（ADR 0004）。

### 5.1 冻结（事务 1）

请求：调剂轮 ID；预期阶段 PREF_CLOSED；供需检查有警告时，带上管理员的确认和原因。

1. 校验角色为管理员。
2. 开启事务，对批次行取排他锁。
3. 校验状态：
   - 批次已结束：返回 STAGE_CLOSED（决策 0019 第 2、13 条）。
   - 本轮已有 COMMITTED 的运行记录：返回 ALLOCATION_ALREADY_EXECUTED。
   - 阶段为 FROZEN：本轮 PLANNED 的运行记录由同一管理员创建时，按重放返回 200 和该运行记录；否则返回 INVALID_STATE_TRANSITION。
   - 不是调剂轮，或不满足 SRS §7.1 的前置条件（含阶段须为 PREF_CLOSED）：返回 ALLOCATION_NOT_READY。
4. 执行核对 SQL，不一致时返回 RECONCILIATION_FAILED（决策 0011 第 5 条）。
5. 供需检查（决策 0007 第 8 条）：有警告而请求未确认时，返回 CONFIRMATION_REQUIRED 和警告内容；已确认的，原因写入流水。
6. 批次的 random_seed 为空时，生成 seed 并按第 4.1 节写入；否则沿用。
7. 把每名学生的调剂志愿序号重新规范化为 1..n（第 2.1 节）；读取输入，构造快照对象，按全序排列，生成规范化文本，计算两个摘要。批次排他锁已阻止并发写入，读取不需要再加锁。
8. 调用算法，在内存中算出方案。
9. 写入运行记录（PLANNED，run_no 为本轮已有运行记录数加 1）和全部明细。
10. 调剂池学生置为 ALLOCATING：`UPDATE batch_student SET match_status = 'ALLOCATING' WHERE batch_id = ? AND match_status = 'UNMATCHED'`，影响行数须等于池人数。
11. 调剂轮阶段 PREF_CLOSED → FROZEN，用条件更新并检查影响行数。
12. 写入流水：冻结操作（运行记录 ID、两个摘要、池人数、重新编号的志愿数）；供需检查的确认；重新冻结时，与上一条 VOIDED 运行记录的输入差异（第 5.5 节）；调剂池每名学生的状态变化各一条，使按学生查询的流水首尾相接。
13. 提交事务。

### 5.2 预览

查看 PLANNED 的运行记录和明细即为预览：方案统计、洗牌顺序、每名学生的结果、依据和未命中原因。预览不重新计算，也没有试算用的种子（决策 0010 第 2、3 条）。只有管理员可以查看（第 6.3 节）。

### 5.3 提交（事务 2）

请求：调剂轮 ID，以及管理员看过的运行记录的 ID。提交的是该轮 PLANNED 的运行记录，每轮至多一条（第 4.2 节的唯一键）。

1. 校验角色为管理员。
2. 开启事务，对批次行取排他锁。
3. 校验状态，按以下顺序：
   - 批次已结束：返回 STAGE_CLOSED（决策 0019 第 2、13 条）。
   - 本轮已有 COMMITTED 的运行记录：返回 ALLOCATION_ALREADY_EXECUTED（决策 0010 第 5 条，不按重放处理）。
   - 不是调剂轮，或调剂轮不在 FROZEN，即没有 PLANNED 的运行记录：返回 ALLOCATION_NOT_READY（SRS §9.5）。
   - PLANNED 的运行记录不是请求中的那一条：返回 INVALID_STATE_TRANSITION。其他管理员可能已作废并重新冻结，这一核对与推进阶段时携带预期阶段的作用相同（建议设计）。
4. 执行核对 SQL，不一致时返回 RECONCILIATION_FAILED。运行记录保持 PLANNED。
5. 快照核对，以下任一项不满足即为不一致，按第 5.4 节处理：
   - 批次的 seed 等于运行记录的 seed；snapshot_json 的 SHA-256 等于 snapshot_sha256；
   - 批次内匹配状态为 ALLOCATING 的学生正好是快照中的调剂池，且没有 UNMATCHED 的学生；
   - 用冻结时的同一段代码从实时数据重建 input（调剂池改取 ALLOCATING 的学生），其 SHA-256 等于 input_sha256。这一项覆盖三层余量、调剂志愿、排除名单和规则参数。
6. 按 sequence_no 升序处理明细。对每条分到题目的明细，调用统一录取服务：
   - 建立 EFFECTIVE 的录取关系，来源取 match_type，保存 teacher_id、topic_id 和快照中的 major_id；志愿命中时关联 application_id；
   - 统一录取服务按 `docs/design/concurrency.md` 的顺序锁定学生、教师、题目、专业配额各行，复查三层余量和唯一有效占位，三层已占用各加 1，学生 ALLOCATING → MATCHED；
   - 录取行的 round_id 都取调剂轮；志愿命中的，调剂志愿 SUBMITTED → CONFIRMED。全部写入后用一条语句回填 allocation_detail.admission_id。
7. 未分到题目的学生 ALLOCATING → MANUAL。
8. 本轮其余 SUBMITTED 的调剂志愿置为 CANCELLED（ALLOCATION_CLOSED），并扣减选报计数。
9. 运行记录 PLANNED → COMMITTED；调剂轮阶段 FROZEN → COMMITTED，轮次状态变为已关闭，调剂志愿封存；人工兜底阶段开始。
10. 写入流水：每条录取和状态变更，以及提交汇总。
11. 提交事务。

任何一步抛出异常，整个事务回滚：没有录取关系写入，计数、志愿、学生匹配状态和运行记录都不变，运行记录仍为 PLANNED，调剂轮仍为 FROZEN。管理员可以重试；重试写入的仍是同一份明细，结果与离线复现一致（决策 0010 第 4 条，AC-43）。

### 5.4 快照不一致

第 5.3 节第 5 步发现不一致时（决策 0010 第 4 条）：

1. 不写入任何录取关系。
2. 在同一事务内执行作废：运行记录 PLANNED → VOIDED，voided_by 为空，void_reason 为 ALLOCATION_SNAPSHOT_MISMATCH；调剂轮 FROZEN → PREF_CLOSED；仍为 ALLOCATING 的调剂池学生改为 UNMATCHED。不一致可能正是池中学生的状态被改动（AC-67），所以这里不要求影响行数等于池人数，实际行数写入流水。
3. 写入流水，记录不一致的项目和差异（只含 ID 和数字）。
4. 提交事务，然后返回 409 ALLOCATION_SNAPSHOT_MISMATCH。这是“被拒绝的请求不写业务流水”的唯一例外（决策 0019 第 14 条）。

冻结期间影响输入的写操作都被拒绝（第 5.6 节），正常流程下不会出现不一致。这一核对用于发现绕过服务的数据修改和程序缺陷。

### 5.5 作废与重新冻结

作废请求：运行记录 ID 和原因（必填，否则 VALIDATION_FAILED）。

1. 开启事务，对批次行取排他锁。
2. 校验状态，按以下顺序：
   - 批次已结束：返回 STAGE_CLOSED（决策 0019 第 2、13 条）。
   - 运行记录为 PLANNED、调剂轮为 FROZEN 时执行作废；运行记录已为 VOIDED、且由同一管理员作废的，按重放返回 200；其他情形返回 INVALID_STATE_TRANSITION。
3. 运行记录 PLANNED → VOIDED，记录 voided_by、voided_at、void_reason；调剂轮 FROZEN → PREF_CLOSED；仍为 ALLOCATING 的学生改为 UNMATCHED。不要求人数等于池人数：绕过服务的修改由提交时的快照核对发现，不应使管理员无法作废。
4. 写入流水，提交事务。

作废后，管理员可以在 PREF_CLOSED 阶段调增名额、标记或取消 EXCLUDED，再重新冻结（决策 0010 第 6 条）。重新冻结按第 5.1 节执行，沿用同一个 seed，run_no 加 1。重新冻结时，把新输入与上一条 VOIDED 运行记录的输入按键比较（学生按 student_id，志愿按 application_id，题目按 topic_id，教师按 teacher_id，配额按 (topic_id, major_id)，排除名单按 (student_id, topic_id)），列出增加、删除和变化的项，写入流水。上一条运行记录的快照与摘要不符时（系统正是因此作废它），无法比较，流水中没有差异。

### 5.6 冻结期间的写保护

调剂轮为 FROZEN 时，以下写操作返回 ALLOCATION_FROZEN（决策 0010 第 3 条；`docs/design/state-machines.md` 第 8.3 节）：调整教师名额、题目容量和专业配额（包括调增）；撤题；人工指派与解除；标记或取消 EXCLUDED；补充参与学生和更正专业快照。

这些操作在取得批次行共享锁之后读取调剂轮的阶段。冻结事务在同一事务内把阶段改为 FROZEN 并提交，READ COMMITTED 下之后的读取都能看到，因此不会有操作在冻结后漏过检查。

### 5.7 实现要点

- 冻结和提交都先完成全部校验，再开始写入（评审意见 6.3 节）。
- 数据库异常（唯一键冲突 1062、CHECK 违反 3819、锁等待超时 1205、死锁 1213）和业务异常都必须传出事务边界，不能在事务内捕获后继续执行。统一录取服务以 REQUIRED 方式加入提交事务，它抛出的异常会把整个事务标记为只能回滚，外层捕获后继续执行会在提交时得到 UnexpectedRollbackException。
- 死锁和锁等待超时按整个事务在边界外重试，最多 3 次（ADR 0004）。
- 冻结和提交持有批次排他锁期间，其他写请求在批次行上等待，锁等待超时为 5 秒（ADR 0004）。两个事务都应在此时间内完成。调剂池 1000 人、题目 300 道、每人 3 个调剂志愿时，冻结约 0.3 秒，提交约 2.7 秒，作废约 0.1 秒，快照约 0.28 MB（2026-12-23 测得）。
- 快照不一致时，提交方法在写入作废之后抛出 `SnapshotMismatchException`，用 `@WriteTransaction(noRollbackFor = ...)` 保留已写入的内容。其他异常照常回滚。
- 冻结时算法在事务内运行，不访问数据库；耗时与池人数和题目数的乘积成正比，在上述规模下可以忽略。

## 6. 复现与复核

### 6.1 复核与离线复现

两种方式的输入都是一条运行记录（snapshot_json、seed、algorithm_version、两个摘要）及其明细，步骤相同：

1. 校验 snapshot_json 的 SHA-256 等于 snapshot_sha256；从中取出 input，重新规范化后的 SHA-256 等于 input_sha256；快照中的 seed 等于运行记录的 seed，也等于批次的 seed。
2. 按 algorithm_version 选择算法实现，重算方案。
3. 与明细逐条比较 sequence_no、student_id、match_type、topic_id、teacher_id、preference_rank、application_id、candidate_count、drawn_index、preference_misses、unmatched_reason_code。

任何一项不同即为不一致，报告第一处不同。复现基于保存的快照，不用同一个 seed 读取已经变化的数据库（决策 0010 第 7 条）。

- **在线复核**：`GET /api/admin/allocation-runs/{id}/verification`，由 `AllocationVerifier` 用执行调剂的同一个算法类重算。
- **离线复现**：`GET /api/admin/allocation-runs/{id}/export` 导出运行记录、快照和明细（只有 ID 和数字），再执行 `python3 scripts/allocation_reference.py --verify <文件>`。脚本是按第 2、3 节独立编写的另一份实现，不依赖应用程序、数据库和 JVM，因此也能发现对进程状态的依赖，例如 HashMap 的迭代顺序。

### 6.2 “已变更”的标注

对 COMMITTED 的运行记录，复核时还要把明细与录取关系的现状对照（决策 0010 第 7 条）：

| 明细 | 现状 | 标注 |
| --- | --- | --- |
| 分到题目 | admission_id 指向的录取关系仍为 EFFECTIVE | 一致 |
| 分到题目 | 该录取关系已为 REVOKED | 已变更；原因、操作者和时间在该生的流水中查看 |
| 未分配 | 该生之后获得了 MANUAL 的录取关系，或被标记为 EXCLUDED | 已变更 |
| 未分配 | 该生仍为 MANUAL | 一致 |

“已变更”不计为不一致。不一致只指第 6.1 节的摘要校验失败或重算结果与明细不同，以及明细与其 admission_id 指向的录取关系在学生或题目上不符。标注在查询时由录取关系的现状得出，不另存字段。

### 6.3 可见范围

- 运行记录、快照、明细和复核结果只有管理员可读（决策 0018）。
- 调剂提交后，学生只看到本人在 COMMITTED 运行记录中的洗牌序号、分配结果和未命中原因；PLANNED 和 VOIDED 的运行记录对学生不可见。学生看不到 seed、其他学生的数据和快照（决策 0019 第 4 条）。
- 调剂志愿只对学生本人和管理员可见，教师在任何时候都看不到（决策 0019 第 4 条，比决策 0009 第 5 条更严格）。提交后，教师和平时一样看到本人题目的录取结果和来源。

## 7. 测试

测试数据中的姓名等信息只用生成的数据（评审意见 3.6 节）。算法测试不需要数据库；执行控制测试使用真实 MySQL（ADR 0005）。

### 7.1 金标准测试（AC-42）

- 仓库中固定 2–3 份快照和 seed，并提交预期结果：洗牌顺序、每条明细，以及快照的两个摘要。输出一旦变化，测试即失败。确属有意的修改，升级算法版本并更新预期文件（评审意见 7.6 节）。
- 建议的三份：
  1. 小规模手工构造：约 8 名学生、5 道题目，覆盖第二志愿命中（AC-17）、随机分配（AC-18）、未分配（AC-19）、排除名单（AC-41）、候选数为 1 时仍调用 `nextInt(1)`。
  2. 小专业：容量 1–3 的题目和占比约 10% 的专业，覆盖专业配额余量为 0 的未命中原因。
  3. 中等规模：用演示数据生成器生成约 200 名学生、60 道题目的快照，生成后固定为文件。
- 空调剂池和只有一名学生的情形写成普通单元测试：不调用随机数，结果分别为空和单条。

### 7.2 性质测试

用随机生成的快照检查以下性质（评审意见 7.6 节）。可以用 jqwik；它与 JUnit 6 的兼容性在 M2 确认，不兼容时改用以固定种子生成输入的参数化测试。

- 三层余量都不超额：每名教师、每道题目、每个题目 × 专业的分配数不超过快照中的余量。
- 每名学生恰有一条明细；只有调剂池中的学生出现在明细中；sequence_no 是 1..n 的排列。
- 命中第 r 个志愿时，前 r − 1 个志愿在该生处理时都不满足 assignable，且 preference_misses 依次列出它们。
- 随机分配时，所选题目属于该时刻的候选集合，drawn_index < candidate_count，且该生没有任何志愿满足 assignable。
- 未分配时，该时刻没有任何题目满足 assignable。
- 排除名单中的组合不会被分配；学生专业不属于面向专业的题目不会被分配。
- 打乱各输入数组的原始顺序后，结果不变（全序排序生效）。
- 同一快照和 seed 运行两次，结果相同。

### 7.3 统计测试

用于发现洗牌和抽取的实现偏差，例如每一步都用 `nextInt(n)` 的错误写法（评审意见 7.6 节）。

- 洗牌：4 名学生共 24 种排列。取 N = 24000 个 seed，统计每种排列出现的次数（期望各 1000 次），做卡方检验，自由度 23，显著性水平 0.001 时临界值约为 49.73。
- 随机抽取：5 道候选题目，N = 10000 个 seed，统计每道题被抽中的次数（期望各 2000 次），自由度 4，临界值约为 18.47。
- 测试用的 seed 取 i = 0..N − 1 的 SHA-256 摘要的低 48 位，而不是连续整数：连续整数作 seed 时，java.util.Random 的首个输出彼此相关。seed 固定，测试结果是确定的，不会偶发失败。

### 7.4 执行控制测试（真实 MySQL）

| 场景 | 预期 | AC |
| --- | --- | --- |
| 在双选轮请求冻结或提交 | ALLOCATION_NOT_READY，数据不变 | AC-16 |
| 调剂志愿填报未结束、存在 ADMITTED 的志愿时冻结 | ALLOCATION_NOT_READY | — |
| 供需检查有警告而未确认 | CONFIRMATION_REQUIRED；确认并填原因后可以冻结，确认写入流水 | — |
| 两个线程同时提交同一条 PLANNED 运行记录 | 恰有一个成功，另一个返回 ALLOCATION_ALREADY_EXECUTED；录取关系数等于方案中分到题目的人数 | AC-21 |
| 提交成功后再次冻结或提交 | ALLOCATION_ALREADY_EXECUTED，不产生二次录取 | AC-21 |
| 在第 k 条录取写入时注入异常 | 整批回滚：录取关系、计数、志愿、学生匹配状态、运行记录都不变，运行记录仍为 PLANNED；重试成功后与离线复现一致 | AC-43 |
| 冻结期间调额、撤题、人工指派与解除、标记或取消 EXCLUDED、补充参与学生 | 都返回 ALLOCATION_FROZEN，数据不变 | — |
| 冻结后用夹具绕过服务修改某题的已占用计数，再提交 | 核对先失败：RECONCILIATION_FAILED（第 5.3 节第 4 步）；运行记录仍为 PLANNED，调剂轮仍为 FROZEN，学生仍为 ALLOCATING，没有录取写入 | — |
| 冻结后用夹具绕过服务调增某题的容量（该教师名下有效题目的容量之和仍不超过其名额），或把某调剂池学生由 ALLOCATING 改为 UNMATCHED，再提交 | 核对通过，快照核对不一致：ALLOCATION_SNAPSHOT_MISMATCH；运行记录为 VOIDED（原因 ALLOCATION_SNAPSHOT_MISMATCH），调剂轮回到 PREF_CLOSED，调剂池学生都为 UNMATCHED，没有录取写入，流水记录差异 | AC-67 |
| 作废后调增名额再重新冻结 | seed 不变；run_no 加 1；流水中有输入差异；最终公示的运行次数等于运行记录数 | — |
| 首次冻结 | 批次 seed 由空变为 48 位以内的值；冻结和其他接口都不接受 seed 参数 | — |

### 7.5 快照与摘要测试

- 规范化文本经解析再序列化，结果逐字节相同。
- 写入 LONGTEXT 再读回，文本逐字节相同，摘要不变。
- 同一份快照在不同 JVM 进程、不同默认时区和默认字符集下，规范化文本和摘要相同。
- 输入数组顺序不同、内容相同的两份快照，规范化文本相同。

### 7.6 与 AC 的对应

| AC | 覆盖方式 |
| --- | --- |
| AC-16 | 第 7.4 节，非调剂轮请求调剂 |
| AC-17、AC-18、AC-19 | 金标准第 1 份快照，以及第 7.2 节的性质 |
| AC-20 | 第 6.1 节的离线复现：冻结、提交后从数据库和导出文件各复现一次，逐条一致 |
| AC-21 | 第 7.4 节，并发提交与重复提交 |
| AC-41 | 金标准第 1 份快照的排除名单，以及第 7.2 节的性质 |
| AC-42 | 第 7.1 节 |
| AC-43 | 第 7.4 节，注入异常后整批回滚并重试 |
| AC-67 | 第 7.4 节，能通过核对的数据修改导致快照不一致 |

## 8. 已知性质与剩余风险

- 算法的已知性质（如实排序不吃亏、前面的学生随机兜底可能占用后面学生的志愿题、“未分配”不代表全局不可行）见 SRS §7.5。
- 首次冻结后 seed 已经确定，管理员看到方案后，理论上可以作废、调整输入再重新冻结来影响结果。本设计用作废原因、输入差异流水和最终公示中的运行次数留痕（决策 0010 后果）；seed 本身不可修改，也没有试算接口。
- 等概率抽取与题目的剩余名额无关。需要按名额均衡时，改为加权抽取并升级算法版本（决策 0010 后果）。
