# 状态机设计

> 版本：M0 基线的一部分，随需求规格说明 v2.0 打 tag `req-v2.0`
> 依据：决策 0006–0015、0019，主要是 0006、0008、0010、0011、0012、0013、0015；评审意见第 5 节
> 对应需求：`docs/requirements/srs.md` §6、BR-11、BR-16、BR-17；AC-32 按本文的迁移表做参数化测试
> 编制日期：2026-12-20
> 性质：设计文档。迁移的集合、触发者和条件来自决策记录，校验的层次顺序来自决策 0019 第 13 条；边编号、层内的校验顺序、重放判定等标为“建议设计”的内容可以在实现中调整，但不得增减迁移。与决策记录或需求文档不一致时，以决策记录和需求文档为准。

## 1. 约定

### 1.1 范围

| 节 | 实体 | 边编号前缀 |
| --- | --- | --- |
| 2 | 志愿 application | APP |
| 3 | 录取关系 admission | ADM |
| 4 | 学生匹配状态 batch_student.match_status | MS |
| 5 | 批次及批次阶段 | BAT |
| 6 | 轮次状态 | RND |
| 7 | 双选轮阶段 | DS |
| 8 | 调剂轮阶段 | AS |
| 9 | 调剂运行记录 allocation_run | RUN |
| 10 | 题目 | TOP |
| 11 | 公示（没有状态） | — |

### 1.2 术语

- **已匹配**：学生持有 PENDING 或 EFFECTIVE 的录取关系，匹配状态为 MATCHED（决策 0006 第 2 条）。
- **调剂轮关闭前 / 关闭后**：以调剂轮的轮次状态变为已关闭（阶段为 COMMITTED 或 SKIPPED）为界。关闭后即人工兜底阶段，直到批次结束（决策 0011 第 1 条）。
- **有效志愿**：SUBMITTED、ADMITTED、CONFIRMED 的志愿，计入每题选报上限和每人志愿上限；WITHDRAWN、RETURNED、CANCELLED 立即释放（决策 0008 第 3 条）。
- **选报计数**：本轮某题的有效志愿数（round_topic_limit.active_count）。
- **三层已占用**：教师、题目、题目 × 专业三个层级的已占用计数，等于对应的 PENDING 与 EFFECTIVE 录取关系数。扣减时按录取行上保存的 teacher_id、topic_id、major_id，不按学生当前的专业（评审意见 DAT-05）。
- **不能重报名单**：本批次中志愿为 RETURNED（TEACHER）或 CANCELLED（STUDENT_DECLINED）的（学生, 题目）组合。之后的双选轮不能再报，调剂时排除（BR-17，决策 0006 第 7 条）。由志愿记录查询得出，不另外存表（建议设计）。
- **系统（SYSTEM）**：由某个操作连带触发的迁移，例如分段推进时退回未处理的申请。它在触发它的操作的事务内执行，流水中的操作者记为 SYSTEM（决策 0006 第 3 条）。
- **封存**：双选轮在 CLOSED、调剂轮在 COMMITTED 时封存本轮志愿，之后本轮志愿不再迁移（决策 0011 第 4 条）。

### 1.3 表格约定

- 迁移表的列为：编号、从、到、触发者、条件、原因码或结果。
- “从”为“—”表示新建记录。
- “条件”中的各项须同时满足，括号内是该项不满足时返回的错误码。
- 每张表后列出同事务副作用。每条迁移连同其副作用和一条业务流水在同一事务内完成，任何一步失败整体回滚（NFR-02、BR-14）。流水只记操作者、时间、状态、原因码、原因文字和相关 ID，不记个人信息；数值型配置记录前后的值，调剂记录运行摘要、调剂池人数和输入差异（评审意见 3.6 节，决策 0019 第 8 条）。

### 1.4 通用规则

按以下顺序判定一个请求的结果：

1. **列出的迁移，条件全部满足**：执行迁移及其副作用。
2. **列出的迁移，某项条件不满足**：返回该项条件对应的错误码，不写入任何数据。
3. **重放**：目标资源已处于请求的目标状态，且由同一操作者造成，返回 200 和当前数据，不写入（评审意见 ENG-09）。以下情形不适用重放：
   - 新建志愿：已有 SUBMITTED 的同轮同题记录时返回 409 DUPLICATE_APPLICATION。
   - 调剂冻结与提交：同一调剂轮已有 COMMITTED 的运行记录时，返回 409 ALLOCATION_ALREADY_EXECUTED，同一管理员的重复请求也是如此（决策 0010 第 5 条）。
4. **其他情形**：未列出的迁移，包括终态的任何出边，返回 409 INVALID_STATE_TRANSITION，不写入任何数据（BR-11，AC-32）。SRS §9.5 有更具体错误码的情形除外，例如调剂冻结、提交不在对应阶段时返回 ALLOCATION_NOT_READY。

补充规定：

- 时间窗以应用服务器的时间为准，按半开区间 [start_at, end_at) 在事务内校验（决策 0011 第 6 条，ADR 0003）。
- 批次已结束后，所有实体不再迁移，写请求返回 STAGE_CLOSED；这一判定先于重放判定（第 1.5 节）。公示、导出和流水仍可以查询（决策 0019 第 2、13 条）。
- 调剂冻结期间（调剂轮进入 FROZEN 后、提交或作废之前），第 8.3 节所列的写操作返回 ALLOCATION_FROZEN（决策 0010 第 3 条）。
- 阶段推进类请求须携带预期的当前阶段。当前阶段与预期不符时，如果当前阶段正是该请求的目标阶段、且由同一管理员推进，按重放处理；否则返回 INVALID_STATE_TRANSITION。这样重复点击不会连续推进两段（建议设计）。调剂的冻结和提交例外：已有 COMMITTED 的运行记录时返回 ALLOCATION_ALREADY_EXECUTED；冻结时阶段已是 FROZEN 的，按 SRS §7.1 处理；其余阶段不符的情形返回 ALLOCATION_NOT_READY（SRS §7.1、§9.5）。
- 每个写事务先锁批次行，再按 `docs/design/concurrency.md` 的全局顺序加锁。推进、结算、调剂冻结与提交取批次行排他锁，在同一事务内完成全部处理（决策 0011 第 8 条，评审意见 6.1 节）。

### 1.5 校验顺序（决策 0019 第 13 条；层内顺序为建议设计）

同一请求有多项条件不满足时，按以下层次返回第一个错误，使测试结果确定。层次之间的顺序是规则（决策 0019 第 13 条），层内各错误码的顺序属于建议设计：

1. 认证、限流、角色和对象归属：UNAUTHENTICATED、RATE_LIMITED、ACCESS_DENIED、NOT_FOUND。
2. 请求参数：VALIDATION_FAILED，例如须填原因而未填。
3. 批次已结束：STAGE_CLOSED（第 1.4 节补充规定）。
4. 重放判定（第 1.4 节第 3 条），包括 ALLOCATION_ALREADY_EXECUTED。
5. 调剂冻结（ALLOCATION_FROZEN）、阶段与时间窗（STAGE_CLOSED、CONFIRM_EXPIRED）、当前分段（NOT_CURRENT_PREFERENCE_STAGE）。
6. 学生状态：STUDENT_EXCLUDED_FROM_BATCH、STUDENT_ALREADY_ADMITTED。
7. 实体状态：INVALID_STATE_TRANSITION；新建志愿时的 DUPLICATE_APPLICATION。
8. 资格与限额：TOPIC_NOT_ELIGIBLE、REAPPLY_NOT_ALLOWED、PREFERENCE_LIMIT_REACHED、APPLICATION_LIMIT_REACHED。
9. 余量：TOPIC_QUOTA_EXHAUSTED、MAJOR_QUOTA_EXHAUSTED、TEACHER_QUOTA_EXHAUSTED，按题目、专业、教师的顺序报告。加锁顺序不变，仍为教师 → 题目 → 专业配额（`docs/design/concurrency.md`）。提交志愿只校验题目和专业两层（APP-1）。
10. 需要确认的警告：CONFIRMATION_REQUIRED。其他条件都满足时才报告，确认后不会再遇到前面各层的错误。

第 3–10 项在加锁后于事务内判定。阶段、时间窗和分段由调用方（教师录取、调剂提交、人工指派、预分配）在调用统一录取服务之前校验；统一录取服务本身按第 6、7、9 项的顺序校验学生状态、志愿状态和三层余量，并以唯一键兜底唯一有效占位。因此对已匹配的学生再次调用统一录取服务，返回 STUDENT_ALREADY_ADMITTED（AC-10、AC-12）。

## 2. 志愿 application

每轮每题一条记录，唯一键 (round_id, student_id, topic_id)。双选轮的志愿和调剂轮的调剂志愿共用本节的状态（决策 0009 第 2 条）。

### 2.1 迁移表

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| APP-1 | — | SUBMITTED | 学生本人 | 本轮的填报阶段（双选轮 FILLING，调剂轮 PREF_FILLING）时间窗内（STAGE_CLOSED）；学生在参与名单中，匹配状态为 UNMATCHED（EXCLUDED：STUDENT_EXCLUDED_FROM_BATCH；MATCHED：STUDENT_ALREADY_ADMITTED）；题目已发布且未撤下（NOT_FOUND）；学生专业属于面向专业（TOPIC_NOT_ELIGIBLE）；（学生, 题目）不在不能重报名单中（REAPPLY_NOT_ALLOWED）；题目余量和该生专业在该题的余量都不小于 1（TOPIC_QUOTA_EXHAUSTED、MAJOR_QUOTA_EXHAUSTED；决策 0017 第 2、7 条，调剂轮为决策 0019 第 3 条），不校验教师余量（在 BR-07、BR-15 下，教师满额时其名下题目也都满额）；该生本轮有效志愿数小于上限，双选轮为 K，调剂轮为调剂志愿个数上限（PREFERENCE_LIMIT_REACHED）；选报计数小于该题本轮的选报上限（APPLICATION_LIMIT_REACHED）；本轮该题没有该生的记录（已有 SUBMITTED：DUPLICATE_APPLICATION；已有 WITHDRAWN：按 APP-3 处理） | 记录志愿序号 |
| APP-2 | SUBMITTED | WITHDRAWN | 学生本人 | 本轮的填报阶段时间窗内（STAGE_CLOSED） | — |
| APP-3 | WITHDRAWN | SUBMITTED | 学生本人 | 同一填报阶段内重报同一题，复用原记录；重新校验 APP-1 的各项条件 | 重新记录志愿序号 |
| APP-4 | SUBMITTED | ADMITTED | 题目所属教师（ACCESS_DENIED） | 双选轮 PROCESSING_k 时间窗内（STAGE_CLOSED）；志愿序号为 k（NOT_CURRENT_PREFERENCE_STAGE）；学生为 UNMATCHED（STUDENT_EXCLUDED_FROM_BATCH、STUDENT_ALREADY_ADMITTED）；三层余量都不小于 1（TOPIC_QUOTA_EXHAUSTED、MAJOR_QUOTA_EXHAUSTED、TEACHER_QUOTA_EXHAUSTED） | 建立 PENDING 录取（ADM-1） |
| APP-5 | SUBMITTED | RETURNED | 题目所属教师（ACCESS_DENIED） | 双选轮 PROCESSING_k 时间窗内（STAGE_CLOSED）；志愿序号为 k（NOT_CURRENT_PREFERENCE_STAGE）；可填写退回理由，学生可见 | TEACHER |
| APP-6 | SUBMITTED | RETURNED | 系统 | 管理员把双选轮从 PROCESSING_k 推进到下一阶段（DS-3、DS-4）时，志愿序号为 k 的 SUBMITTED | PHASE_TIMEOUT |
| APP-7 | SUBMITTED | CANCELLED | 系统 | 同一事务内，该生本轮另一志愿被录取（APP-4） | STUDENT_ADMITTED |
| APP-8 | SUBMITTED | CANCELLED | 系统 | 管理员撤下该题（TOP-9） | TOPIC_WITHDRAWN |
| APP-9 | SUBMITTED | CANCELLED | 系统 | 管理员把该生标记为 EXCLUDED（MS-11、MS-12） | STUDENT_EXCLUDED |
| APP-10 | SUBMITTED | CANCELLED | 系统 | 调剂提交（AS-4）时未命中的调剂志愿，包括该生被随机分配或未分到题目的情形 | ALLOCATION_CLOSED |
| APP-11 | SUBMITTED | CONFIRMED | 系统 | 调剂提交（AS-4）时命中的调剂志愿 | 建立 EFFECTIVE 录取（ADM-2） |
| APP-12 | ADMITTED | CONFIRMED | 学生本人 | 双选轮 CONFIRMING 时间窗内（尚未开始：STAGE_CLOSED；已过 end_at：CONFIRM_EXPIRED） | 录取关系 PENDING → EFFECTIVE（ADM-6） |
| APP-13 | ADMITTED | CANCELLED | 学生本人 | 同 APP-12 | STUDENT_DECLINED；录取关系 PENDING → CANCELLED（ADM-7） |
| APP-14 | ADMITTED | CANCELLED | 系统 | 管理员把双选轮从 CONFIRMING 推进到 CLOSED（DS-5）时仍为 ADMITTED | CONFIRM_TIMEOUT；录取关系 PENDING → CANCELLED（ADM-7） |
| APP-15 | ADMITTED | CANCELLED | 系统 | 管理员解除该志愿对应的 PENDING 录取（ADM-8） | ADMIN_REVOKED |

适用范围：APP-4 至 APP-7、APP-12 至 APP-15 只用于双选轮；APP-10、APP-11 只用于调剂轮；APP-1 至 APP-3、APP-8、APP-9 两类轮次都适用。

### 2.2 同事务副作用

| 迁移 | 副作用 |
| --- | --- |
| APP-1、APP-3 | 该题本轮选报计数 +1，在选报限额行上校验不超过上限；该生本轮有效志愿数 +1，在学生守护行锁内校验不超过上限（该数不设计数器，在锁内统计，见 `docs/design/database.md` 第 3 节，决策 0019 第 19 条） |
| APP-2、APP-5 至 APP-10、APP-13 至 APP-15 | 该题本轮选报计数 −1；该生本轮有效志愿数 −1 |
| APP-4 | 见 ADM-1：三层已占用各 +1，建立唯一有效占位；该生本轮其余 SUBMITTED 的志愿按 APP-7 关闭；学生 UNMATCHED → MATCHED（MS-3）。本志愿的选报计数不变，ADMITTED 仍计入 |
| APP-5、APP-13 | （学生, 题目）进入不能重报名单 |
| APP-11、APP-12 | 选报计数不变，CONFIRMED 仍计入 |

### 2.3 说明

- **终态**：CONFIRMED、CANCELLED。录取被解除时，已为 CONFIRMED 的志愿保持不变，解除在录取关系层完成（决策 0006 第 3 条、0012 第 4 条）。
- **WITHDRAWN**：唯一的出边是 APP-3，只在本轮填报阶段内可用；轮次封存后冻结。
- **RETURNED**：没有出边，轮次封存后冻结。之后的双选轮能否再报同一题，按不能重报名单判定：TEACHER 不能，PHASE_TIMEOUT 可以；再报时在新轮次新建记录。
- **调整顺序**：填报阶段内，学生用一次“保存顺序”操作重排本轮全部 SUBMITTED 志愿的序号，状态不变（决策 0008 第 2 条）。双选轮推进到 PROCESSING_1 时，每名学生的志愿序号规范化为 1..n 并锁定（DS-2）。调剂轮同样在 PREF_FILLING 内调整顺序，推进到 PREF_CLOSED 时序号规范化为 1..n（AS-2，决策 0019 第 3 条）。
- **封存时的状态**：双选轮在 CONFIRMING 开始时已没有 SUBMITTED（各分段结束时退回），结算后没有 ADMITTED；调剂轮提交时，SUBMITTED 全部变为 CONFIRMED 或 CANCELLED。因此封存后本轮只有 WITHDRAWN、RETURNED、CONFIRMED、CANCELLED。
- **CANCELLED 后的重报**：CANCELLED 是终态，不能复用。同一填报阶段内，学生被标记为 EXCLUDED（APP-9）后又被取消排除，不能再报这条记录对应的题目，请求返回 INVALID_STATE_TRANSITION。这是“CANCELLED 为终态”和唯一键共同的结果。
- 教师不能撤销自己的录取，误操作由管理员解除（决策 0006 第 5 条）。

## 3. 录取关系 admission

批次内的录取关系保留全部历史记录。只有 PENDING、EFFECTIVE 占用三层名额和唯一有效占位，由唯一键 (batch_id, student_id, active_flag) 兜底，active_flag 在有效时为 1，否则为 NULL（评审意见 DAT-04）。

### 3.1 迁移表

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| ADM-1 | — | PENDING | 教师 | 经 APP-4 | 来源 DUAL_SELECTION；关联该志愿和轮次 |
| ADM-2 | — | EFFECTIVE | 系统 | 调剂提交（AS-4），明细为志愿命中 | 来源 ALLOCATION_PREFERENCE；关联命中的调剂志愿（APP-11） |
| ADM-3 | — | EFFECTIVE | 系统 | 调剂提交（AS-4），明细为随机分配 | 来源 ALLOCATION_RANDOM；不关联志愿 |
| ADM-4 | — | EFFECTIVE | 管理员 | 人工兜底阶段（STAGE_CLOSED）；须填原因（VALIDATION_FAILED）；学生为 MANUAL（STUDENT_EXCLUDED_FROM_BATCH、STUDENT_ALREADY_ADMITTED）；题目已通过且未撤下（INVALID_STATE_TRANSITION）；学生专业属于面向专业（TOPIC_NOT_ELIGIBLE）；三层余量都不小于 1（TOPIC_QUOTA_EXHAUSTED、MAJOR_QUOTA_EXHAUSTED、TEACHER_QUOTA_EXHAUSTED）；（学生, 题目）在排除名单中时，须确认警告并在原因中写明（CONFIRMATION_REQUIRED） | 来源 MANUAL（决策 0012 第 2 条） |
| ADM-5 | — | EFFECTIVE | 管理员 | 第一轮填报开始前，即批次阶段为 TOPIC_REVIEW（STAGE_CLOSED）；学生为 UNMATCHED；其余条件同 ADM-4 | 来源 PRE_ASSIGNED（可选功能，决策 0012 第 6 条） |
| ADM-6 | PENDING | EFFECTIVE | 学生本人 | 经 APP-12 | — |
| ADM-7 | PENDING | CANCELLED | 学生本人或系统 | 经 APP-13（拒绝）或 APP-14（逾期结算） | 志愿原因码 STUDENT_DECLINED 或 CONFIRM_TIMEOUT |
| ADM-8 | PENDING | REVOKED | 管理员 | 须填原因；不在调剂冻结期间（ALLOCATION_FROZEN） | 志愿 ADMITTED → CANCELLED（ADMIN_REVOKED，APP-15） |
| ADM-9 | EFFECTIVE | REVOKED | 管理员 | 须填原因；不在调剂冻结期间（ALLOCATION_FROZEN） | 关联的志愿为 CONFIRMED 时保持不变 |

### 3.2 同事务副作用

| 迁移 | 副作用 |
| --- | --- |
| ADM-1 至 ADM-5 | 三层已占用各 +1；录取行保存 teacher_id、topic_id 和学生当时的专业快照 major_id；建立唯一有效占位；学生 → MATCHED（MS-3、MS-8、MS-10） |
| ADM-6 | 计数不变（决策 0006 第 1 条） |
| ADM-7 至 ADM-9 | 按录取行保存的 teacher_id、topic_id、major_id 把三层已占用各 −1；释放唯一有效占位；学生匹配状态在调剂轮关闭前变为 UNMATCHED（MS-4），关闭后变为 MANUAL（MS-5） |

### 3.3 说明

- **终态**：CANCELLED、REVOKED。EFFECTIVE 的唯一出边是 ADM-9。
- PENDING 只存在于双选轮的处理阶段和确认阶段。双选轮结算后不再有 PENDING，因此调剂轮关闭后的解除只会是 ADM-9。
- 拒绝或逾期释放的名额，本轮不再补录，进入下一轮的余量池；处理期间管理员解除释放的名额，在本轮余下的处理中，包括当前分段，就可以使用（决策 0006 第 4 条）。
- 管理员解除不恢复该生因这次录取而被关闭（APP-7）的其余志愿：该生本轮不再被处理，参加下一轮；如果这是最后一个双选轮，则进入调剂池（决策 0006 第 5 条）。
- 调剂、人工指派和预分配的录取直接为 EFFECTIVE，不需要确认，也不能拒绝（决策 0006 第 8 条）。

## 4. 学生匹配状态 batch_student.match_status

每名参与学生在每个批次有一条记录，保存专业快照（决策 0014 第 5 条）。匹配状态在学生守护行锁内，与录取、确认、取消、解除同事务维护（评审意见 DAT-09）。

### 4.1 迁移表

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| MS-1 | — | UNMATCHED | 管理员 | 导入参与名单（第一轮填报开始前，STAGE_CLOSED）或补充参与学生，调剂轮关闭前；补充须填原因（SRS §2.3 第 6 项）；调剂冻结期间不能补充（ALLOCATION_FROZEN） | 保存专业快照；补充不改变已冻结的配额分母 |
| MS-2 | — | MANUAL | 管理员 | 调剂轮关闭后补充参与学生，须填原因 | 保存专业快照 |
| MS-3 | UNMATCHED | MATCHED | 教师或管理员 | 教师录取（ADM-1）或预分配（ADM-5） | — |
| MS-4 | MATCHED | UNMATCHED | 学生、系统或管理员 | 调剂轮关闭前，录取被拒绝或逾期取消（ADM-7），或被解除（ADM-8、ADM-9） | — |
| MS-5 | MATCHED | MANUAL | 管理员 | 调剂轮关闭后，录取被解除（ADM-9） | 进入人工兜底池 |
| MS-6 | UNMATCHED | ALLOCATING | 系统 | 调剂冻结（AS-3） | 进入快照中的调剂池 |
| MS-7 | ALLOCATING | UNMATCHED | 管理员或系统 | 作废运行记录（AS-5），或提交时快照不一致（AS-6） | — |
| MS-8 | ALLOCATING | MATCHED | 系统 | 调剂提交（AS-4），分到题目（ADM-2、ADM-3） | — |
| MS-9 | ALLOCATING | MANUAL | 系统 | 调剂提交（AS-4），未分到题目 | 进入人工兜底池 |
| MS-10 | MANUAL | MATCHED | 管理员 | 人工指派（ADM-4） | — |
| MS-11 | UNMATCHED | EXCLUDED | 管理员 | 须填原因；不在调剂冻结期间（ALLOCATION_FROZEN） | 该生的 SUBMITTED 志愿按 APP-9 关闭 |
| MS-12 | MANUAL | EXCLUDED | 管理员 | 须填原因 | 同 MS-11 |
| MS-13 | EXCLUDED | UNMATCHED | 管理员 | 取消排除，须填原因；调剂轮关闭前；不在调剂冻结期间（ALLOCATION_FROZEN） | — |
| MS-14 | EXCLUDED | MANUAL | 管理员 | 取消排除，须填原因；调剂轮关闭后 | — |
| MS-15 | UNMATCHED | —（移出参与名单） | 管理员 | 第一轮填报开始前（STAGE_CLOSED） | 删除参与记录（建议设计：只允许 UNMATCHED，已预分配的先解除） |

### 4.2 说明

- **没有终态**。每个状态在批次进行中都有出边；批次结束（BAT-2）后不再变化。
- 已匹配的学生不能直接标记为 EXCLUDED，须先解除录取（决策 0012 第 5 条）。MATCHED → EXCLUDED 未列出，返回 INVALID_STATE_TRANSITION。
- 被标记为 EXCLUDED 的学生不能提交、重报或调整志愿，双选轮和调剂轮都适用；统一录取服务也拒绝为其建立录取。两种情况都返回 STUDENT_EXCLUDED_FROM_BATCH（决策 0012 第 5 条）。
- 第一轮填报开始后，学生只能通过 MS-11 退出本批次，不能从参与名单中删除（决策 0012 第 5 条、0014 第 5 条）。
- 冻结期间不会出现新的 UNMATCHED：补充学生、解除、取消排除都被拒绝，也不存在 PENDING 的录取。因此调剂提交后，批次内没有 UNMATCHED 和 ALLOCATING 的学生（不变量 I5）。

## 5. 批次

### 5.1 迁移表

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| BAT-1 | 草稿 | 进行中 | 管理员（启动批次） | 批次结构有效：1–3 个双选轮，末尾唯一一个调剂轮；各阶段时间窗有效（VALIDATION_FAILED）（FR-01，决策 0011 第 1 条、0019 第 1 条） | 批次阶段进入 TOPIC_REVIEW，启动早于它的 start_at 时，start_at 改为启动的时刻；之后的配置调整按决策 0011、0013 的时间窗进行 |
| BAT-2 | 进行中 | 已结束 | 管理员 | 调剂轮已关闭；所有参与学生都为 MATCHED 或 EXCLUDED（INVALID_STATE_TRANSITION）（决策 0011 第 11 条）；已发布最终公示，且最新的最终公示在最后一次录取变更之后发布（INVALID_STATE_TRANSITION）；核对通过（RECONCILIATION_FAILED）（决策 0011 第 5 条、0019 第 2 条） | 人工兜底阶段结束；此后不再接受写操作，各实体不再迁移；公示、导出和流水仍可以查询 |

终态：已结束。

草稿状态下，管理员可以修改批次的全部配置，启动时按 BAT-1 校验（决策 0019 第 1 条）。

BAT-2 中的“调剂轮已关闭”来自批次结构：人工兜底阶段在调剂轮提交或跳过后开始，到批次结束为止（决策 0011 第 1 条）。

### 5.2 批次阶段

批次进行中依次经过以下三段。只有出题与审核期有阶段代码；后两段由轮次状态判定，不另设代码。

| 批次阶段 | 开始 | 结束 | 主要操作 |
| --- | --- | --- | --- |
| 出题与审核期（TOPIC_REVIEW） | BAT-1 | 第一轮推进到 FILLING（DS-1），即题目发布 | 教师在 end_at 之前申报和修改题目；管理员审核、配置名额与参与名单、预分配（决策 0011 第 1 条） |
| 轮次期 | 第一轮 FILLING 开始 | 调剂轮关闭（COMMITTED 或 SKIPPED） | 各轮按第 7、8 节推进 |
| 人工兜底阶段 | 调剂轮关闭 | BAT-2 | 人工指派、解除、标记或取消 EXCLUDED、调额、最终公示（决策 0012） |

TOPIC_REVIEW 的时间窗同样可以提前推进或延长，之后各阶段按第 7.3 节的规则顺延（决策 0011 第 6、7 条、0019 第 12 条）。end_at 之后，教师不能再提交或修改题目，管理员仍可以审核，直到推进到第一轮填报。

## 6. 轮次状态

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| RND-1 | 未开始 | 进行中 | 管理员 | 双选轮推进到 FILLING（DS-1）；调剂轮推进到 PREF_FILLING（AS-1） | — |
| RND-2 | 进行中 | 已关闭 | 系统 | 双选轮推进到 CLOSED（DS-5）；调剂轮提交（AS-4） | 封存本轮志愿 |
| RND-3 | 未开始 | 已关闭 | 系统 | 调剂轮被跳过（AS-7） | — |

- 终态：已关闭。已关闭的轮次不能重开（决策 0011 第 7 条）。
- 轮次按序号依次进行：第一轮从 TOPIC_REVIEW 推进；之后每一轮只能在上一轮已关闭后开始。
- “两轮之间”指上一轮已关闭、下一轮尚未开始的时段，调减名额只在此时、第一轮填报开始前和人工兜底阶段允许（决策 0013 第 4 条）。

## 7. 双选轮阶段

阶段依次为 FILLING → PROCESSING_1 … PROCESSING_K → CONFIRMING → CLOSED，互不重叠，由管理员推进（决策 0008 第 4 条、0011 第 2、5 条）。K 取 1–3，K = 1 时 PROCESSING_1 之后直接是 CONFIRMING。

### 7.1 迁移表

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| DS-1 | —（轮次未开始） | FILLING | 管理员 | 第一轮：批次阶段为 TOPIC_REVIEW；之后各轮：上一轮已关闭。核对通过（RECONCILIATION_FAILED）。供需检查：第一轮总量不足时阻止（SUPPLY_INSUFFICIENT）；其他不足项为警告，须管理员确认并填写原因（CONFIRMATION_REQUIRED）（决策 0007 第 8 条） | 轮次 未开始 → 进行中（RND-1）；冻结本轮的 K 和各题选报上限。第一轮另外：题目发布（TOP-8），题目内容与面向专业锁定，专业配额分母冻结，双选轮数冻结（决策 0019 第 17 条），TOPIC_REVIEW 结束 |
| DS-2 | FILLING | PROCESSING_1 | 管理员 | 核对通过 | 每名学生本轮的志愿序号规范化为 1..n 并锁定（决策 0008 第 2 条） |
| DS-3 | PROCESSING_k | PROCESSING_k+1（k < K） | 管理员 | 核对通过 | 志愿序号为 k 的 SUBMITTED 按 APP-6 退回（PHASE_TIMEOUT） |
| DS-4 | PROCESSING_K | CONFIRMING | 管理员 | 核对通过 | 同 DS-3（序号为 K）；此后本轮没有 SUBMITTED |
| DS-5 | CONFIRMING | CLOSED | 管理员 | 核对通过 | 结算，见第 7.2 节 |

终态：CLOSED。

### 7.2 结算（DS-5）

在一个持有批次行排他锁的事务内依次完成（决策 0011 第 8 条）：

1. 本轮仍为 ADMITTED 的志愿按 APP-14 取消（CONFIRM_TIMEOUT），对应的录取关系按 ADM-7 取消，释放三层名额，学生回到 UNMATCHED（MS-4）。
2. 封存本轮志愿；轮次 进行中 → 已关闭（RND-2）。
3. 生成未匹配池和余量池的快照。快照只用于审计和 AC-15 的核对，运行时的资格以学生匹配状态为准。
4. 如果本轮是最后一个双选轮，且批次内没有 UNMATCHED 的学生：调剂轮置为 SKIPPED（AS-7），轮次 未开始 → 已关闭（RND-3），人工兜底阶段开始。

结算后，管理员可以发布本轮公示（决策 0015 第 2 条）。

### 7.3 说明

- 推进前显示影响预览（例如“将退回 N 条申请、取消 M 条逾期录取”），二次确认后执行（决策 0011 第 5 条）。
- 提前推进时，把当前阶段的 end_at 和下一阶段的 start_at 改为推进时刻，记入流水；其余时间窗不变（决策 0011 第 6 条、0019 第 12 条）。
- 提前还是逾期，以下一阶段的 start_at 为准，下一阶段总在推进时刻开始。两个阶段首尾相接时，它就是当前阶段的 end_at；管理员在两个阶段之间留有间隔时，在间隔内推进按提前处理，下一阶段立即开始、仍按原定时间结束（建议设计）。
- 推进前可以延长当前阶段，包括 end_at 已过但尚未推进的情况，须填写原因。延长只改时间窗，不改变阶段（决策 0011 第 7 条）。
- 顺延：当前阶段的实际结束晚于其 end_at（延长，或在 end_at 之后才推进）时，之后尚未开始的各阶段整体顺延同样的时长，各自的时长不变。批次阶段 TOPIC_REVIEW 和调剂轮的 PREF_FILLING 同样适用（决策 0019 第 12 条）。
- 填报开始前修改 K，系统按新的分段数重新生成该轮处理分段及之后各阶段的时间窗，原有各阶段保持其时长，新增的处理分段取规则参数表第 3 节的默认时长；开始后 K 不可修改（决策 0008 第 1 条、0019 第 12 条）。
- 重新生成时，管理员在两个阶段之间留出的间隔也保持不变，新增的阶段紧接上一阶段。第一轮填报开始前修改双选轮数时用同样的方法：新增的双选轮排在调剂轮之前，取默认时长，调剂志愿填报随之移动（建议设计）。
- 阶段开始后，它的时间窗只能通过推进和延长改变；尚未开始的阶段，时间窗可以逐项调整（规则参数表第 3 节）。
- 阶段是否开放由 `StageService` 统一判断：是当前阶段，且当前时刻在 [start_at, end_at) 内。

## 8. 调剂轮阶段

阶段依次为 PREF_FILLING → PREF_CLOSED → FROZEN → COMMITTED；被跳过时为 SKIPPED（决策 0011 第 3 条、0010 第 3–6 条）。PREF_CLOSED、FROZEN、COMMITTED 不设时长，由管理员推进。

### 8.1 迁移表

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| AS-1 | —（轮次未开始） | PREF_FILLING | 管理员 | 最后一个双选轮已关闭；调剂轮未被跳过；核对通过（RECONCILIATION_FAILED） | 轮次 未开始 → 进行中（RND-1）；冻结调剂志愿个数上限和各题选报上限（默认参与学生人数，决策 0020） |
| AS-2 | PREF_FILLING | PREF_CLOSED | 管理员 | 核对通过 | 调剂志愿填报结束；每名学生的调剂志愿序号规范化为 1..n（决策 0019 第 3 条） |
| AS-3 | PREF_CLOSED | FROZEN | 管理员（冻结） | 前置条件（SRS §7.1，ALLOCATION_NOT_READY）；本轮没有 COMMITTED 的运行记录（ALLOCATION_ALREADY_EXECUTED）；核对通过；供需检查的警告须管理员确认并填写原因（CONFIRMATION_REQUIRED） | 首次冻结时生成 seed 并写入批次；剩余的调剂志愿序号重新规范化为 1..n；写入快照；调剂池学生按 MS-6 置为 ALLOCATING；运行记录按 RUN-1 新建为 PLANNED，写入明细；重新冻结时把输入差异写入流水 |
| AS-4 | FROZEN | COMMITTED | 管理员（按调剂轮提交该轮 PLANNED 的运行记录） | 本轮没有 COMMITTED 的运行记录（ALLOCATION_ALREADY_EXECUTED）；是调剂轮，且处于 FROZEN，即本轮恰有一个 PLANNED 的运行记录（ALLOCATION_NOT_READY）；核对通过（RECONCILIATION_FAILED）；实时数据与快照一致（否则按 AS-6 处理） | 见第 8.2 节 |
| AS-5 | FROZEN | PREF_CLOSED | 管理员（作废） | 须填原因（VALIDATION_FAILED）；运行记录为 PLANNED（INVALID_STATE_TRANSITION） | 运行记录按 RUN-3 置为 VOIDED；调剂池学生按 MS-7 回到 UNMATCHED |
| AS-6 | FROZEN | PREF_CLOSED | 系统 | 提交时实时数据与快照不一致 | 不写入任何录取；运行记录按 RUN-3 置为 VOIDED，原因记为 ALLOCATION_SNAPSHOT_MISMATCH，操作者 SYSTEM；调剂池学生按 MS-7 回到 UNMATCHED；本事务提交后，提交请求返回 409 ALLOCATION_SNAPSHOT_MISMATCH（决策 0010 第 4 条） |
| AS-7 | —（轮次未开始） | SKIPPED | 系统 | 最后一个双选轮结算（DS-5）时，批次内没有 UNMATCHED 的学生 | 轮次 未开始 → 已关闭（RND-3）；人工兜底阶段开始 |

终态：COMMITTED、SKIPPED。FROZEN → PREF_CLOSED 是整个模型中唯一的回退（决策 0011 第 3 条）。

### 8.2 提交（AS-4）的同事务副作用

1. 按明细的处理序号，逐条调用统一录取服务：志愿命中的按 ADM-2 建立录取，命中的调剂志愿按 APP-11 置为 CONFIRMED；随机分配的按 ADM-3 建立录取。学生按 MS-8 置为 MATCHED。
2. 未分到题目的学生按 MS-9 置为 MANUAL。
3. 本轮其余 SUBMITTED 的调剂志愿按 APP-10 置为 CANCELLED（ALLOCATION_CLOSED）。
4. 运行记录按 RUN-2 置为 COMMITTED；轮次 进行中 → 已关闭（RND-2），调剂志愿封存；人工兜底阶段开始。
5. 任何一步失败，整个事务回滚：运行记录仍为 PLANNED，阶段仍为 FROZEN，学生仍为 ALLOCATING，可以重试（决策 0010 第 4 条，AC-43）。

### 8.3 冻结期间的写保护

调剂轮处于 FROZEN 时，以下写操作返回 ALLOCATION_FROZEN（决策 0010 第 3 条、0013 第 4、6 条、0014 第 5 条）：

- 调整教师名额、题目容量和专业配额（含调增）；
- 撤题（TOP-9）；
- 人工指派与解除（ADM-4、ADM-8、ADM-9）；
- 标记或取消 EXCLUDED（MS-11 至 MS-14）；
- 修改参与名单：补充学生（MS-1、MS-2）、更正专业快照。

在 PREF_CLOSED 阶段（作废之后、重新冻结之前），管理员可以调增名额、标记或取消 EXCLUDED，再重新冻结（决策 0010 第 6 条）。

## 9. 调剂运行记录 allocation_run

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| RUN-1 | — | PLANNED | 系统 | 冻结（AS-3）；本轮没有 PLANNED 和 COMMITTED 的运行记录 | 保存 seed 的拷贝、算法版本、快照与两个摘要，写入全部明细 |
| RUN-2 | PLANNED | COMMITTED | 管理员 | 提交（AS-4） | 明细回填录取关系 ID |
| RUN-3 | PLANNED | VOIDED | 管理员或系统 | 管理员作废，须填原因（AS-5）；或提交时快照不一致（AS-6） | 记录作废原因、操作者和时间；明细保留 |

- 终态：COMMITTED、VOIDED。提交后不可撤销，纠错走人工兜底（决策 0010 第 5 条）。
- 每个调剂轮任何时刻至多一个 PLANNED，全程至多一个 COMMITTED，由唯一键保证（见 `docs/design/allocation.md`）。调剂轮为 FROZEN 当且仅当本轮恰有一个 PLANNED 的运行记录。
- 提交按调剂轮进行，提交的是本轮 PLANNED 的运行记录：本轮已有 COMMITTED 的运行记录时返回 ALLOCATION_ALREADY_EXECUTED，没有 PLANNED 的运行记录时返回 ALLOCATION_NOT_READY。作废不是 PLANNED 的运行记录（COMMITTED 或 VOIDED），返回 INVALID_STATE_TRANSITION；同一管理员重复作废按重放处理。

## 10. 题目

题目在出题与审核期由教师创建。第一轮填报开始即题目发布（决策 0013 第 2 条）。

### 10.1 迁移表

| 编号 | 从 | 到 | 触发者 | 条件 | 原因码或结果 |
| --- | --- | --- | --- | --- | --- |
| TOP-1 | — | 草稿 | 教师 | 批次阶段为 TOPIC_REVIEW，且在其 end_at 之前（STAGE_CLOSED） | 容量默认为 1（决策 0013 第 7 条） |
| TOP-2 | 草稿 | 待审核 | 教师本人 | 同 TOP-1；要求、类型、来源和研究内容都已填写（VALIDATION_FAILED，建议设计）；同一教师名下有效题目的容量之和不超过教师名额（BR-07） | — |
| TOP-3 | 待审核 | 已通过 | 管理员 | 发布前；BR-07 合计校验 | 可填写审核意见 |
| TOP-4 | 待审核 | 已退回 | 管理员 | 发布前 | 可填写审核意见，教师可见 |
| TOP-5 | 已退回 | 待审核 | 教师本人 | 同 TOP-1；修改后重新提交；内容完整和 BR-07 合计校验同 TOP-2 | — |
| TOP-6 | 已通过 | 待审核 | 教师本人 | 同 TOP-1；题目上没有 PENDING 或 EFFECTIVE 的录取，例如预分配（INVALID_STATE_TRANSITION）（决策 0013 第 3 条）；BR-07 合计校验 | 修改内容后回到待审核 |
| TOP-7 | 草稿、待审核、已退回、已通过 | 已撤下 | 教师本人或管理员 | 发布前（STAGE_CLOSED）；题目上有录取时，须先由管理员解除（INVALID_STATE_TRANSITION）（决策 0013 第 6 条） | — |
| TOP-8 | 草稿、待审核、已退回 | 已撤下 | 系统 | 发布时，即第一轮推进到 FILLING（DS-1） | 不再进入本批次（决策 0013 第 2 条） |
| TOP-9 | 已通过 | 已撤下 | 管理员 | 发布后，任何阶段；不在调剂冻结期间（ALLOCATION_FROZEN）；题目上没有 PENDING 或 EFFECTIVE 的录取，须先解除（INVALID_STATE_TRANSITION）（决策 0013 第 6 条） | 题目上的 SUBMITTED 志愿按 APP-8 取消（TOPIC_WITHDRAWN），释放选报名额 |

### 10.2 说明

- **终态**：已撤下。已撤下的题目不在列表中展示，也不再是 BR-07 合计中的有效题目；有效题目指待审核和已通过的题目（决策 0013 第 5 条）。
- 每次审核都替换上一次的审核意见；教师修改或重新提交时保留。
- 发布后不再有草稿、待审核、已退回的题目（TOP-8），已通过的唯一出边是 TOP-9。
- 发布后，题目的名称、要求、类型、来源、研究内容和面向专业锁定，教师不能再改容量；容量和专业配额由管理员按决策 0013 第 4 条调整（决策 0013 第 3 条）。
- 草稿、待审核、已退回状态下修改内容不改变状态；内容没有变化的保存不写入数据，已通过的题目也不因此回到待审核。
- “题目上有录取”按题目的已占用计数判断，它等于 PENDING 与 EFFECTIVE 的录取数（第 13 节 I6）。
- TOP-7 的条件是发布前，不是出题与审核期的时间窗内：end_at 之后教师不能再提交或修改，但仍可以撤下（SRS BR-02）。
- BR-07 合计校验不满足时拒绝，返回 QUOTA_SUM_EXCEEDED（SRS §9.5）。

## 11. 公示

公示没有状态，不在本文的迁移表中。

- 每次公示保存为不可变的快照并编号。之后的人工修改不改变已发布的快照，只能发布新的版本（决策 0015 第 4 条）。
- 本轮公示：双选轮结算（DS-5）之后可以发布，只包含已确认的双选结果（决策 0015 第 1、2 条）。
- 最终公示：调剂轮已提交或已跳过，且所有参与学生都为 MATCHED 或 EXCLUDED 时可以发布；列出该批次调剂的运行次数（决策 0015 第 2、3 条）。
- 最终公示发布后又有录取变更（人工兜底阶段只会是 ADM-4、ADM-9）时，须先发布新的最终公示版本，批次才能结束（BAT-2，决策 0019 第 2 条）。批次结束后，已发布的公示仍可以查询。

## 12. 终态与出边检查

开发计划第 3.2 节的完成标准要求：每个非终态都有出边，或注明“轮次封存后冻结”；终态没有出边。下表逐项核对。所有实体在批次结束（BAT-2）后都不再迁移。

| 实体 | 状态 | 终态 | 出边 |
| --- | --- | --- | --- |
| 志愿 | SUBMITTED | 否 | APP-2、APP-4 至 APP-11 |
| 志愿 | WITHDRAWN | 否 | APP-3（仅本轮填报阶段内）；轮次封存后冻结 |
| 志愿 | RETURNED | 否 | 无；轮次封存后冻结 |
| 志愿 | ADMITTED | 否 | APP-12 至 APP-15 |
| 志愿 | CONFIRMED | 是 | 无 |
| 志愿 | CANCELLED | 是 | 无 |
| 录取关系 | PENDING | 否 | ADM-6 至 ADM-8 |
| 录取关系 | EFFECTIVE | 否 | ADM-9 |
| 录取关系 | CANCELLED | 是 | 无 |
| 录取关系 | REVOKED | 是 | 无 |
| 学生匹配状态 | UNMATCHED | 否 | MS-3、MS-6、MS-11、MS-15 |
| 学生匹配状态 | MATCHED | 否 | MS-4、MS-5 |
| 学生匹配状态 | ALLOCATING | 否 | MS-7、MS-8、MS-9 |
| 学生匹配状态 | MANUAL | 否 | MS-10、MS-12 |
| 学生匹配状态 | EXCLUDED | 否 | MS-13、MS-14 |
| 批次 | 草稿 | 否 | BAT-1 |
| 批次 | 进行中 | 否 | BAT-2 |
| 批次 | 已结束 | 是 | 无 |
| 轮次 | 未开始 | 否 | RND-1、RND-3 |
| 轮次 | 进行中 | 否 | RND-2 |
| 轮次 | 已关闭 | 是 | 无 |
| 双选轮阶段 | FILLING | 否 | DS-2 |
| 双选轮阶段 | PROCESSING_k | 否 | DS-3（k < K）或 DS-4（k = K） |
| 双选轮阶段 | CONFIRMING | 否 | DS-5 |
| 双选轮阶段 | CLOSED | 是 | 无 |
| 调剂轮阶段 | PREF_FILLING | 否 | AS-2 |
| 调剂轮阶段 | PREF_CLOSED | 否 | AS-3 |
| 调剂轮阶段 | FROZEN | 否 | AS-4、AS-5、AS-6 |
| 调剂轮阶段 | COMMITTED | 是 | 无 |
| 调剂轮阶段 | SKIPPED | 是 | 无 |
| 调剂运行记录 | PLANNED | 否 | RUN-2、RUN-3 |
| 调剂运行记录 | COMMITTED | 是 | 无 |
| 调剂运行记录 | VOIDED | 是 | 无 |
| 题目 | 草稿 | 否 | TOP-2、TOP-7、TOP-8 |
| 题目 | 待审核 | 否 | TOP-3、TOP-4、TOP-7、TOP-8 |
| 题目 | 已退回 | 否 | TOP-5、TOP-7、TOP-8 |
| 题目 | 已通过 | 否 | TOP-6、TOP-7（发布前）；TOP-9（发布后） |
| 题目 | 已撤下 | 是 | 无 |

## 13. 跨实体不变量

以下不变量在每次事务提交后都成立。AC-32 和并发测试在每个用例之后检查。`docs/design/database.md` 第 5 节对每项各给出一条核对查询（I4 只查 ALLOCATING 一侧），推进前和结束批次前执行（决策 0011 第 5 条、0019 第 2 条）。

| 编号 | 不变量 |
| --- | --- |
| I1 | 学生为 MATCHED，当且仅当该生在本批次恰有一条 PENDING 或 EFFECTIVE 的录取关系；其他匹配状态下没有这样的录取关系 |
| I2 | 志愿为 ADMITTED，当且仅当有一条 PENDING 的录取关系关联该志愿 |
| I3 | PENDING 的录取关系只存在于进行中的双选轮，且该轮处于 PROCESSING_1 至 CONFIRMING 之间 |
| I4 | 学生为 ALLOCATING，当且仅当调剂轮处于 FROZEN，且该生在本轮 PLANNED 运行记录的调剂池中 |
| I5 | 调剂轮关闭前没有 MANUAL 的学生；调剂轮关闭后没有 UNMATCHED 和 ALLOCATING 的学生 |
| I6 | 教师、题目、题目 × 专业的已占用计数，分别等于按录取行保存的 teacher_id、topic_id、(topic_id, major_id) 统计的 PENDING 与 EFFECTIVE 录取关系数，且不超过对应的名额、容量、有效配额 |
| I7 | 每轮每题的选报计数，等于该题本轮 SUBMITTED、ADMITTED、CONFIRMED 的志愿数，且不超过选报上限；每名学生本轮的有效志愿数不超过本轮上限 |
| I8 | 双选轮进入 CONFIRMING 后，本轮没有 SUBMITTED 的志愿；轮次关闭后，本轮没有 SUBMITTED 和 ADMITTED 的志愿 |
| I9 | 每个调剂轮至多一个 PLANNED 和至多一个 COMMITTED 的运行记录；调剂轮为 FROZEN 当且仅当恰有一个 PLANNED |
| I10 | 已撤下的题目上没有 SUBMITTED 的志愿，也没有 PENDING 或 EFFECTIVE 的录取关系 |
| I11 | EXCLUDED 的学生没有 SUBMITTED 的志愿，也没有 PENDING 或 EFFECTIVE 的录取关系 |
| I12 | 志愿的 RETURNED 和 CANCELLED 都带有本文第 2.1 节规定的原因码 |

## 14. AC-32 的测试方法

AC-32 按本文的迁移表做参数化测试（决策 0006 后果）：

1. **操作清单**：对每个实体列出可以作用于它的操作。
   - 志愿：提交或重报、撤回、调整顺序、录取、退回、确认、拒绝、解除对应录取、分段推进、结算、撤题、标记 EXCLUDED、调剂提交。
   - 录取关系：确认、拒绝、结算、解除。
   - 学生匹配状态：教师录取、预分配、人工指派、解除、标记 EXCLUDED、取消排除、冻结、作废、提交、补充参与学生、移出参与名单。
   - 批次、轮次与阶段：开始批次、各阶段推进、冻结、提交、作废、结束批次。
   - 题目：新建、提交审核、审核通过、审核退回、修改后重新提交、撤下。
2. **列出的迁移**：对“状态 × 操作”中属于迁移表的组合，构造满足全部条件的夹具，断言目标状态、原因码、同事务副作用和一条业务流水；再逐项破坏条件，断言返回该项的错误码且数据不变。
3. **未列出的组合**：在合法的阶段和时间窗内构造夹具，使状态是唯一不满足的条件；断言返回 409 INVALID_STATE_TRANSITION，且涉及的表与业务流水都没有变化。第 1.4 节规定的重放、ALLOCATION_ALREADY_EXECUTED，以及调剂冻结、提交不在对应阶段时的 ALLOCATION_NOT_READY，按例外断言。
4. **终态**：对每个终态执行该实体的全部操作，都被拒绝。
5. **不变量**：每个用例结束后检查第 13 节的不变量，并执行核对 SQL。
6. **命名**：测试名带 AC 编号和边编号，例如 AC-32 的 APP-4 用例，便于生成“AC → 测试”追踪表。

不在 AC-32 范围内、由其他用例覆盖的内容：时间窗与迟到写入（AC-14、AC-29、AC-39），分段规则（AC-35），逾期结算（AC-36），调剂执行控制（AC-21、AC-43）。
