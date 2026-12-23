# 数据库设计

> 状态：初版（2026-12-20）。由需求文档 v1.2 §8.3、§8.4 迁出，按评审意见 3.3 节和决策记录修订。各列的类型、默认值和索引见 `docs/design/schema.sql`：它由 `SchemaDocumentTests` 从迁移后的数据库生成，并在每次构建时核对。
> 依据：需求规格 §5–§7；ADR 0003–0005；决策记录 0006–0019。

## 1. 约定

- InnoDB，字符集 utf8mb4，排序规则 utf8mb4_0900_ai_ci（不区分大小写和重音，唯一键也是如此）；每张表显式声明（ADR 0005）。
- 表名、列名用小写 snake_case。
- 时间列用 `DATETIME(3)`，存 UTC（ADR 0003）。
- 计数器（occupied、active_count）用 UNSIGNED，加 `CHECK (occupied <= capacity)` 一类约束；计数器与明细在同一事务内更新，并提供核对 SQL（评审意见 DAT-05）。
- application、admission、operation_log 等热点子表不建物理外键，由应用层校验（评审意见 3.3 节“外键”）。
- 表结构只通过 Flyway 迁移修改（ADR 0005）。新增迁移后运行 `./mvnw test -Dtest=SchemaDocumentTests -Dschema.write=true` 重新生成 `schema.sql`。
- 配置类的表建外键；外键检查会对父行加共享锁，这些父行（批次、人员、专业、轮次、题目）要么已按全局顺序先加锁，要么不会被业务事务加排他锁。
- 取值固定的代码列用 VARCHAR 加 CHECK，不用 ENUM。需求规格只给出中文名称的状态，代码如下：

| 列 | 代码 |
| --- | --- |
| `selection_batch.status` | DRAFT 草稿、IN_PROGRESS 进行中、CLOSED 已结束 |
| `selection_round.status` | NOT_STARTED 未开始、IN_PROGRESS 进行中、CLOSED 已关闭 |
| `selection_round.round_type` | DUAL_SELECTION 双选轮、ALLOCATION 调剂轮 |
| `topic.review_status` | DRAFT 草稿、PENDING_REVIEW 待审核、APPROVED 已通过、RETURNED 已退回、WITHDRAWN 已撤下 |

## 2. 实体

| 表 | 关键字段（示意） | 说明 |
| --- | --- | --- |
| `sys_user` | id, username, password_hash, role, enabled, disabled_by | 每个账号一个角色；只停用不删除（决策 0014）；disabled_by 为停用它的管理员，用来判断重复请求是否由同一操作者发出（需求规格 §9.3） |
| `major` | id, name | 专业 |
| `student` | id, user_id, student_no, name, major_id, class_name, profile | profile 为个人简介和技能 |
| `teacher` | id, user_id, teacher_no, name, title, research_area, contact | 职称、研究方向、联系方式（决策 0014） |
| `selection_batch` | id, name, status, started_by, random_seed, created_at | started_by 为启动批次的管理员，用来判断重复启动是否由同一人发出（需求规格 §9.3）；random_seed 在首次冻结时写入，之后不可修改（决策 0010） |
| `batch_stage` | id, batch_id, stage_type, start_at, end_at | 批次级阶段，目前只有 TOPIC_REVIEW |
| `batch_student` | batch_id, student_id, major_id, match_status, status_changed_by, joined_at, added_by | 参与名单，added_by 为加入该生的管理员，用来判断重复补充是否由同一人发出（需求规格 §9.3）；主键为 (batch_id, student_id)，加锁时按主键只锁一行；major_id 为专业快照（决策 0014）；match_status 在学生守护锁内维护；status_changed_by 为标记或取消 EXCLUDED 的管理员，状态因其他原因改变时为空，用途同上 |
| `batch_major_count` | batch_id, major_id, participant_count, frozen_at | 各专业参与人数的快照，第一轮填报开始（DS-1）时写入，作为 BR-08 冻结的分母 n；某题的 N 为其各面向专业的 participant_count 之和（面向专业在发布时锁定）。此前的配额计算按参与名单的实时人数（决策 0007 第 4 条、0019 第 18 条） |
| `selection_round` | id, batch_id, round_no, round_type, status, stage, stage_changed_by, preference_limit, default_application_limit | stage_changed_by 为推进到当前阶段的管理员，用来判断重复推进是否由同一人发出（需求规格 §9.3），系统触发时为空；preference_limit 即 K（决策 0008）；未开始的轮次 stage 为空；default_application_limit 为每题选报上限的默认值，调剂轮为空，表示取参与学生人数（决策 0009、0020） |
| `round_stage` | id, round_id, stage_type, start_at, end_at | 时间窗按半开区间校验（决策 0011） |
| `round_settlement` | round_id, unmatched_students, free_places, settled_at | 双选轮结算时的未匹配池和余量池（BR-12）：前者为学生 ID 的数组；后者为教师和题目都有余量的题目，含教师、题目和各专业的余量。只用于审计和核对，写入后不修改，程序不据此判断 |
| `teacher_quota` | batch_id, teacher_id, capacity, occupied | |
| `topic` | id, batch_id, teacher_id, title, requirements, topic_type, topic_source, content, capacity, occupied, review_status, status_changed_by, review_comment | 发布后内容锁定（决策 0013）；草稿只须有名称，其余文本在提交审核时校验；status_changed_by 为造成当前状态的操作者，系统触发时为空，用来判断重复请求是否由同一操作者发出（需求规格 §9.3） |
| `topic_eligible_major` | topic_id, major_id | 面向专业（决策 0007） |
| `topic_major_quota` | topic_id, major_id, calculated_quota, override_quota, override_by, override_at, override_reason, effective_quota, occupied | effective_quota 为生成列 `COALESCE(override_quota, calculated_quota)`（评审意见 DAT-06） |
| `round_topic_limit` | round_id, topic_id, application_limit, active_count | 每轮每题的选报上限与有效志愿数 |
| `application` | id, round_id, student_id, topic_id, preference_rank, status, reason_code, reason_text, apply_reason, submitted_at, updated_at | 志愿；reason_code 见需求规格 §6 |
| `admission` | id, batch_id, student_id, topic_id, teacher_id, major_id, source, status, active_flag, application_id, round_id, created_at, decided_at, decided_by | 单表保留全部记录；round_id 为产生该录取的轮次，包括调剂轮，人工指派和预分配时为空；active_flag 为生成列，PENDING、EFFECTIVE 时为 1，否则为 NULL（评审意见 DAT-04）；decided_at、decided_by 为最近一次确认、拒绝、取消或解除的时间和操作者，系统触发时操作者为空，用来判断重复请求是否由同一操作者发出（需求规格 §9.3） |
| `allocation_run` | id, batch_id, round_id, run_no, status, algorithm_version, seed, snapshot_json, input_sha256, snapshot_sha256, pool_size, preference_count, random_count, unassigned_count, triggered_by, started_at, finished_at, committed_by, committed_at, voided_by, voided_at, void_reason, planned_flag, committed_flag | snapshot_json 为规范化 JSON，存 LONGTEXT；planned_flag、committed_flag 为生成列，状态为 PLANNED、COMMITTED 时分别为 1，否则为 NULL（`docs/design/allocation.md` 第 4.2 节） |
| `allocation_detail` | run_id, sequence_no, student_id, major_id, match_type, topic_id, teacher_id, preference_rank, application_id, candidate_count, drawn_index, preference_misses, unmatched_reason_code, admission_id | 洗牌顺序与分配依据（`docs/design/allocation.md` 第 4.3 节） |
| `publication` | id, batch_id, round_id, version_no, content_snapshot, published_at, publisher_id | round_id 为空表示最终公示；version_no 在每一轮（或最终公示）内从 1 开始；content_snapshot 为 JSON，含公示允许的个人信息；行只增加，不修改（决策 0015） |
| `operation_log` | id, batch_id, round_id, actor_id, action, entity_type, entity_id, student_id, topic_id, before_state, after_state, reason_code, reason, created_at | 只追加不修改，按 id 排序；actor_id 为空表示 SYSTEM；action、entity_type 的取值见 `oplog` 包的 `OperationType`、`EntityType`；before_state、after_state 为 JSON 对象，例如 `{"status": "SUBMITTED"}`；没有单列主键的对象，entity_id 取主键中除批次、轮次、题目外的一列（教师名额为 teacher_id，参与记录为 student_id，专业配额为 major_id），选报限额取 topic_id；before/after 只记状态和 ID，不记个人信息；数值型配置（名额、容量、配额、选报上限、K、时间窗）记录前后的值，调剂的运行摘要、调剂池人数和输入差异按 `docs/design/allocation.md` 记录（决策 0007 第 5 条、0019 第 8 条） |

需求文档 v1.2 的 `active_admission` 由 `admission` 单表取代：只保存当前占位会丢失取消历史，调剂明细和公示快照也无法稳定引用。

## 3. 唯一约束与检查

| 表 | 约束 | 用途 |
| --- | --- | --- |
| `selection_round` | UNIQUE (batch_id, round_no) | |
| `batch_student` | 主键 (batch_id, student_id) | |
| `batch_major_count` | 主键 (batch_id, major_id) | |
| `round_settlement` | 主键 (round_id) | |
| `teacher_quota` | 主键 (batch_id, teacher_id) | |
| `topic_major_quota` | 主键 (topic_id, major_id) | |
| `round_topic_limit` | 主键 (round_id, topic_id) | |
| `application` | UNIQUE (round_id, student_id, topic_id) | 同一填报阶段撤回后重报复用原记录（WITHDRAWN → SUBMITTED） |
| `admission` | UNIQUE (batch_id, student_id, active_flag) | 每名学生在批次内至多一条有效录取；MySQL 唯一索引允许多个 NULL |
| `allocation_run` | UNIQUE (round_id, run_no)、UNIQUE (round_id, planned_flag)、UNIQUE (round_id, committed_flag) | 每个调剂轮至多一个 PLANNED、至多一个 COMMITTED 的运行记录；不满足状态的行为 NULL，不受唯一键限制 |
| `allocation_detail` | UNIQUE (run_id, student_id)、UNIQUE (run_id, sequence_no) | |
| 计数器所在表 | CHECK (occupied <= capacity)，专业配额为 CHECK (occupied <= effective_quota)；CHECK (active_count <= application_limit)；UNSIGNED 使计数器不能减到 0 以下（1690） | 违反时只回滚当前语句，异常必须传出事务边界（ADR 0004） |

唯一键负责防重复，不负责容量；容量由守护行上的计数器在锁内判断（`docs/design/concurrency.md`）。

每名学生每轮的有效志愿数（BR-10 的个人上限）不设计数器：持有该生的 batch_student 行锁后，用普通查询统计该生本轮 SUBMITTED、ADMITTED、CONFIRMED 的志愿数，不用范围 `COUNT ... FOR UPDATE`（决策 0019 第 19 条；ADR 0004 第 3 条的计数器只用于多名学生竞争的名额和限额）。修改该生志愿的事务都先持有这一行锁或批次排他锁，所以锁内统计的结果稳定。

## 4. 行预生成

- `topic_major_quota` 的行在题目审核通过时一次性生成；`round_topic_limit` 的行在题目审核通过时按各轮的默认选报上限生成，没有默认值的调剂轮在轮次开放时按参与学生人数生成。0 表示不可选。
- 这两张表的行只在题目为已通过时有效。已通过的题目被教师修改而回到待审核时，行保持不变；管理员此时调整容量也不改动它们。再次审核通过时按当时的容量、面向专业和轮次更新：重算配额，新增专业补行，不再面向的专业删行（连同覆盖值），高于新容量的覆盖值截断并记入流水（决策 0019 第 6 条）；补齐新增轮次的限额，已有的限额不变。
- 第一轮填报开始前增加双选轮时，为已通过的题目补齐新一轮的限额行；减少时连同限额行一起删除。
- 修改某轮的默认选报上限时，该轮中等于原默认值的限额一并修改，与原默认值不同的视为逐题调整过，保持不变。调剂轮的默认值改为空时，删除等于原默认值的行，轮次开放时再生成。
- 逐题设置调剂轮的上限而该题还没有限额行时，当时就生成这一行；轮次开放时只补齐其余题目。
- `teacher_quota` 的行在管理员首次设置该教师的名额时生成，没有这一行表示尚未设置。
- 待审核的题目没有生效的专业配额：调整其容量不读写 `topic_major_quota`，审核通过时按当时的容量生成。
- 运行期缺行按配置错误拒绝，不做懒创建：懒创建会引出间隙锁死锁（评审意见 DAT-09）。

## 5. 核对 SQL

推进阶段前、结束批次前和每次并发测试后执行，违规行数必须为 0（决策 0011 第 5 条、0019 第 2 条）。每项一条查询，返回违规的行；编号 I1–I12 见 `docs/design/state-machines.md` 第 13 节。下表覆盖需求规格 §10.3 的 8 项不变量。

| 编号 | 查询（返回违规的行） | 对应 |
| --- | --- | --- |
| C1 | 学生的 PENDING、EFFECTIVE 录取数与 match_status 不符：为 MATCHED 而录取数不为 1，或不是 MATCHED（含不在参与名单中）而录取数不为 0 | I1；§10.3 第 1、6 项 |
| C2 | ADMITTED 的志愿没有关联的 PENDING 录取，或 PENDING 的录取关联的志愿不是 ADMITTED | I2 |
| C3 | PENDING 的录取所在轮次不是进行中的双选轮，或该轮阶段不在 PROCESSING_1 至 CONFIRMING 之间 | I3 |
| C4 | ALLOCATING 的学生所在批次的调剂轮不处于 FROZEN，或该生不在该轮 PLANNED 运行记录的明细中 | I4（只查 ALLOCATING 一侧，见下文）；§10.3 第 8 项 |
| C5 | 调剂轮关闭前有 MANUAL 的学生；调剂轮关闭后有 UNMATCHED 或 ALLOCATING 的学生 | I5；§10.3 第 8 项 |
| C6 | teacher_quota、topic、topic_major_quota 的 occupied 不等于按录取行保存的 teacher_id、topic_id、(topic_id, major_id) 统计的 PENDING、EFFECTIVE 录取数 | I6；§10.3 第 2、4 项 |
| C7 | round_topic_limit.active_count 不等于该轮该题 SUBMITTED、ADMITTED、CONFIRMED 的志愿数 | I7；§10.3 第 4、5 项 |
| C8 | 学生本轮 SUBMITTED、ADMITTED、CONFIRMED 的志愿数超过本轮上限（双选轮为 K，调剂轮为调剂志愿个数上限）；统计口径同第 3 节 | I7；§10.3 第 5 项 |
| C9 | 已进入 CONFIRMING 或 CLOSED 的双选轮有 SUBMITTED 的志愿；已关闭的轮次有 SUBMITTED 或 ADMITTED 的志愿 | I8；§10.3 第 7 项 |
| C10 | 同一调剂轮的 PLANNED 或 COMMITTED 运行记录多于一条；调剂轮处于 FROZEN，而 PLANNED 的运行记录不是恰好一条，或不处于 FROZEN 而有 PLANNED 的运行记录 | I9 |
| C11 | 已撤下的题目上有 SUBMITTED 的志愿，或有 PENDING、EFFECTIVE 的录取 | I10 |
| C12 | EXCLUDED 的学生有 SUBMITTED 的志愿，或有 PENDING、EFFECTIVE 的录取 | I11 |
| C13 | RETURNED、CANCELLED 的志愿没有原因码，或原因码不属于该状态的取值（`docs/design/state-machines.md` 第 2.1 节） | I12 |
| C14 | 同一教师名下有效题目（待审核、已通过）的容量之和超过该教师在本批次的名额 | BR-07；§10.3 第 3 项 |

实现在 `reconciliation` 包（`ReconciliationMapper.xml`）。计数器不超过上限由第 3 节的 CHECK 约束保证，C6、C7 不再重复检查。

C4 只查 ALLOCATING 一侧。冻结后池内学生被改为其他状态，属于快照不一致，由提交时的快照核对发现（`docs/design/allocation.md` 第 5.3 节第 5 步），返回 ALLOCATION_SNAPSHOT_MISMATCH，而不是 RECONCILIATION_FAILED（AC-67）。I4 的另一侧因此不列入核对。

## 6. M2 的结论

- **operation_log 不分区、不归档**：按 1000 名学生、2 个双选轮和 1 个调剂轮估算，每人每轮至多 3 个志愿，每个志愿 2–4 次状态变更，一个批次约 3 万条。按批次、学生、题目各建一个二级索引；InnoDB 的二级索引末尾带主键，可以直接按写入顺序读取。
- **不设版本号列，不用乐观锁**：名额、志愿、录取的并发写入都在守护行的锁内完成，状态迁移用带原状态的条件更新，阶段推进要求携带预期的当前阶段。配置类数据（批次配置、本人题目）很少有两人同时修改，后写的覆盖先写的，流水保留数值型配置前后的值；题目的文本不写入流水（决策 0019 第 8 条）。
