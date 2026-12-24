# 页面与接口设计

> 状态：与 v1.0.0-rc.2 一致（2026-12-23）。由需求文档 v1.2 §9.1、§9.2 迁出，按评审意见第 10 节第 9 项和决策记录补充接口。接口的字段和状态码以 springdoc 导出的 `docs/api/openapi.json` 为准，本文说明总体清单和设计理由。
> 依据：需求规格 §4、§9；`docs/design/architecture.md` 第 5 节的命名约定。

## 1. 页面

| 角色 | 页面 |
| --- | --- |
| 公共 | 登录、当前批次与阶段提示、首页待办卡片；地址不存在或属于其他角色时，转到本角色首页 |
| 管理员 | 人员导入与参与名单、批次与阶段管理、名额与专业配额、题目审核、轮次推进与统计（含影响预览和供需检查）、调剂（冻结、预览、提交、作废）、人工兜底、公示与导出、业务流水查询 |
| 教师 | 我的题目、本段待处理申请、录取与退回、本人名额与结果、个人资料 |
| 学生 | 可选题目列表与详情、我的志愿（填报、排序、撤回）、调剂志愿、录取结果（确认、拒绝）、公示查询、个人资料 |

页面显示当前阶段、截止时间、剩余名额和不可操作的原因；最终权限和规则由服务端保证。

已实现的管理员页面如下。它们共用带菜单的布局（`AdminLayout.vue`）；新页面在 `router/index.ts` 中加一条子路由，填写 `meta.menu` 的出现在菜单中，图标在 `AdminLayout.vue` 的 `ICONS` 中指定；路径不在某个菜单项之下的用 `meta.menuPath` 指明所属的菜单项。同一批次的各页面由顶部的 `BatchHeader.vue` 互相链接；路径不在其中的页面（例如题目）用 `meta.tab` 指明标出哪一个链接。

| 路径 | 页面 |
| --- | --- |
| `/admin` | 转到 `/admin/batches` |
| `/admin/batches` | 批次列表：状态和当前阶段 |
| `/admin/batches/new` | 新建批次 |
| `/admin/batches/{id}` | 批次配置：轮次设置、时间窗、启动批次；已冻结的内容不可修改，旁边说明原因。推进到下一阶段（先显示影响预览和供需，再确认），延长当前阶段；截止时间已过时说明正在等待推进 |
| `/admin/batches/{id}/participants` | 参与名单：查询、导入、补充、删除，更正名单或人员的专业，标记和取消排除；第一轮填报开始后不能导入和删除，旁边说明原因 |
| `/admin/batches/{id}/quotas` | 名额与供需：总量和各专业的余量与未匹配人数，标出不足的；教师名额可以修改多个后一次保存 |
| `/admin/batches/{id}/topics` | 题目列表：按状态和关键字查询；条件和页码保存在地址中，查看题目后返回时不变 |
| `/admin/batches/{id}/statistics` | 轮次统计：按轮次查看参与学生、志愿和录取的状态，结算时的未匹配人数和余量，各题按志愿顺位的有效志愿数 |
| `/admin/batches/{id}/allocation` | 调剂：前置条件和供需，冻结；方案的统计与明细，提交或作废；全部运行记录，复核，下载供离线复现的文件 |
| `/admin/batches/{id}/fallback` | 人工兜底：待指派的学生（第一轮填报开始前为预分配），指派题目，标记排除；本批次的录取，解除；不能操作时说明原因 |
| `/admin/batches/{id}/publications` | 公示与结束：各双选轮结算后发布，未结算的说明原因；最终公示、导出结果、结束批次；查看已发布的各个版本 |
| `/admin/batches/{id}/logs` | 流水：本批次的变更，可以按学号或题目查询；条件和页码保存在地址中 |
| `/admin/topics/{id}` | 题目：全部字段，审核、撤下，调整容量、专业配额的覆盖值和各轮选报上限；链接到本题的流水 |
| `/admin/imports` | 人员导入：下载模板，导入学生和教师，列出文件的全部错误，下载新账号的初始密码清单；查询和新增专业。清单只在页面打开期间保留，没有下载就离开时先询问 |
| `/admin/users` | 账号：查询、新建管理员、重置密码、停用；新密码只在对话框中显示一次 |

已实现的教师和学生页面如下。它们共用 `UserLayout.vue`；顶栏（`App.vue`）有“批次”和“个人资料”两个链接，批次的页面从首页的批次进入；同一批次的各页面由顶部的 `UserBatchHeader.vue` 互相链接，它还显示批次的当前阶段和截止时间。

| 路径 | 页面 |
| --- | --- |
| `/teacher`、`/student` | 首页：本人的批次、当前阶段、截止时间和待办（学生待确认的录取、被教师退回的志愿，教师本段待处理的申请数） |
| `/teacher/profile`、`/student/profile` | 个人资料：教师的职称、研究方向和联系方式，学生的简介和技能 |
| `/teacher/batches/{id}/topics` | 我的题目：名额、有效题目的容量之和，新增、修改、提交审核、撤下；不能修改时只能查看，并说明原因 |
| `/teacher/batches/{id}/applications` | 处理申请：名额、各题目的余量和本段处理的志愿序号；按题目和“只看本段可处理的”筛选；录取前须确认，退回时可以填写理由；不能录取或退回时说明原因 |
| `/teacher/batches/{id}/admissions` | 录取结果：录取到本人题目的学生、来源和状态，包括待学生确认的 |
| `/student/batches/{id}/topics` | 可选题目列表：当前轮次、已报志愿数与 K、不能提交的原因；填报题目，可以写申请理由；关键字、“仅显示可报”和页码保存在地址中。调剂志愿也在这里填报，列表上方说明调剂的规则 |
| `/student/topics/{id}` | 题目详情，也可以填报，不能填报时说明原因；地址中带有批次和列表的筛选条件，用于返回列表 |
| `/student/batches/{id}/applications` | 我的志愿：各轮的志愿和调剂志愿、状态和退回理由；填报期内可以撤回，或调整顺序后一次保存；说明分段处理或调剂的规则 |
| `/student/batches/{id}/admissions` | 录取结果：全部录取的来源和状态；待确认的在确认阶段确认或拒绝，其他时候说明原因；调剂提交后显示本人的处理顺序、分配结果和未命中的志愿 |
| `/teacher/batches/{id}/publications`、`/student/batches/{id}/publications` | 公示：先显示最新的一份，可以改看其他轮次和旧版本；按学号、姓名、题目或教师的查找和分页在浏览器中完成 |

## 2. 接口草案

统一前缀 `/api`；`{id}` 为资源标识。状态迁移用 `POST .../{id}/<动作>`。

### 2.1 认证与公共

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| POST | `/auth/login` | 表单登录，返回 JSON | ADR 0002 |
| GET | `/auth/me` | 当前用户的用户名、角色和姓名（管理员没有姓名）；未登录返回 401 并下发 CSRF cookie | ADR 0002 |
| POST | `/auth/logout` | 退出，返回 204 | ADR 0002 |
| GET | `/batches` | 有权访问的批次，带当前阶段和截止时间：管理员为全部批次；学生为参与名单中有本人的批次，教师为有本人名额的批次，都不含草稿 | 支撑能力 |
| GET | `/publications?batchId=`、`/publications/{id}` | 本批次的公示：全部版本的列表（新的在前），某个版本的内容；不属于本批次的学生和教师返回 403 | FR-06 |

### 2.2 管理员

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| POST | `/admin/imports/students`、`/admin/imports/teachers` | 导入人员（整份校验），见第 2.8 节 | FR-15 |
| GET / POST | `/admin/majors` | 查询全部专业，或按名称新增（不区分大小写，重名返回 VALIDATION_FAILED）；不提供修改和删除 | FR-15 |
| GET | `/admin/users` | 查询账号；可按角色 `role` 和部分用户名 `username` 筛选，按用户名排序 | FR-15 |
| POST | `/admin/users` | 创建管理员账号（学生和教师的账号随导入建立），返回账号和初始密码 | FR-15 |
| POST | `/admin/users/{id}/reset-password` | 重置密码，返回账号和新密码；该账号的会话全部失效 | FR-15 |
| POST | `/admin/users/{id}/disable` | 停用账号，该账号的会话全部失效；不能停用自己（403 ACCESS_DENIED） | FR-15 |
| POST | `/admin/students/{id}/correct-major` | 更正人员的专业（须填原因），不改变参与名单中的专业快照 | FR-15 |
| GET | `/admin/batches/{id}/participants` | 查询参与名单，按学号排序；可按部分学号或姓名 `keyword`、专业快照 `majorId` 和匹配状态 `matchStatus` 筛选；人员的当前专业与快照不同时一并返回 | FR-15 |
| POST | `/admin/batches/{id}/participants/import` | 导入参与名单（只限第一轮填报开始前），见第 2.6 节 | FR-15 |
| POST | `/admin/batches/{id}/participants` | 按学号 `studentNo` 补充一名参与学生（须填原因），返回 201；学生已由同一管理员加入时返回 200，没有变化 | FR-15 |
| POST | `/admin/batches/{id}/participants/{studentId}/correct-major` | 更正专业快照（须填原因） | FR-15 |
| DELETE | `/admin/batches/{id}/participants/{studentId}` | 从参与名单删除学生（只限第一轮填报开始前） | FR-15 |
| POST | `/admin/batches` | 创建批次（按模板生成轮次和阶段），给出名称、双选轮数（默认 2）和出题与审核期的开始时间 | FR-01 |
| GET | `/admin/batches/{id}` | 批次、各轮次、各阶段的时间窗和当前阶段 | FR-01 |
| POST | `/admin/batches/{id}/start` | 启动批次（校验批次结构和时间窗）；早于出题与审核期原定的开始时间时，该阶段从启动时开始 | FR-01 |
| PUT | `/admin/batches/{id}/rounds` | 配置双选轮数、K、默认选报上限、调剂志愿个数上限和时间窗，见第 2.5 节 | FR-01 |
| GET | `/admin/batches/{id}/teacher-quotas` | 分页列出全部教师及其名额、占用和有效题目的容量之和，可按部分工号或姓名 `keyword` 筛选 | FR-02 |
| PUT | `/admin/batches/{id}/teacher-quotas` | 批量配置教师名额，包括首次设置，见第 2.7 节 | FR-02 |
| GET | `/admin/batches/{id}/quota-statistics` | 名额、容量和配额的占用，以及总量和按专业的供需 | FR-02 |
| PUT | `/admin/rounds/{id}/topic-limits` | 批量配置选报上限 | FR-02 |
| GET | `/admin/topics/{id}/quotas` | 题目的容量、占用、各专业配额和各轮选报上限 | FR-02 |
| PUT | `/admin/topics/{id}/capacity` | 调整题目容量（发布后只限管理员） | FR-02 |
| PUT | `/admin/topics/{id}/major-quotas` | 覆盖专业配额（须填原因），可以一次覆盖多个专业 | FR-02 |
| GET | `/admin/topics?batchId=` | 分页查询题目，可按状态 `status`、教师 `teacherId` 和关键字 `keyword`（名称、工号、姓名）筛选；已撤下的题目只在 `status=WITHDRAWN` 时返回 | FR-03 |
| GET | `/admin/topics/{id}` | 题目的全部字段和教师 | FR-03 |
| POST | `/admin/topics/{id}/review` | 审核：`decision` 为 APPROVE（通过）或 RETURN（退回），可填审核意见 `comment` | FR-03 |
| POST | `/admin/topics/{id}/withdraw` | 管理员撤题；发布后撤题时取消题目上 SUBMITTED 的志愿 | FR-08、决策 0013 |
| GET | `/admin/rounds/{id}/advance-preview` | 推进前的影响预览与供需检查，见第 2.9 节 | FR-04 |
| POST | `/admin/rounds/{id}/advance` | 推进阶段；警告须带确认和原因，见第 2.9 节 | FR-04 |
| POST | `/admin/batches/{id}/extend-stage` | 延长当前阶段（须填原因），见第 2.9 节 | FR-04 |
| GET | `/admin/rounds/{id}/statistics` | 参与学生、本轮志愿和录取按状态的数量，结算时的未匹配人数和余量；各题按志愿顺位的有效志愿数，有效志愿多的在前，分页，可按题目名称或教师姓名 `keyword` 筛选 | FR-04、决策 0008 |
| POST | `/admin/rounds/{id}/allocation/freeze` | 冻结并生成方案 | FR-05 |
| GET | `/admin/rounds/{id}/allocation` | 调剂概况：填报了调剂志愿的人数、供需、已有的运行记录 | FR-05 |
| GET | `/admin/allocation-runs/{id}` | 运行记录：方案的统计、种子、算法版本和摘要 | FR-05 |
| GET | `/admin/allocation-runs/{id}/details?matchType=&keyword=&page=&size=` | 方案明细（预览）：洗牌序号、分配依据和未命中原因 | FR-05 |
| GET | `/admin/allocation-runs/{id}/verification` | 用保存的快照重算并与明细比较，附提交后被人工修改的条数 | FR-05、NFR-05 |
| GET | `/admin/allocation-runs/{id}/export` | 导出快照、摘要和明细，供离线复现 | NFR-05 |
| POST | `/admin/rounds/{id}/allocation/commit` | 提交该调剂轮 PLANNED 的运行记录 | FR-05 |
| POST | `/admin/allocation-runs/{id}/void` | 作废方案（须填原因） | FR-05 |
| GET | `/admin/batches/{id}/admissions?source=&keyword=&page=&size=` | 本批次待确认和已生效的录取，按学号排列 | FR-14 |
| GET | `/admin/batches/{id}/participants/{studentId}/assignable-topics?keyword=&page=&size=` | 指派时可选的题目，见第 2.12 节 | FR-14 |
| POST | `/admin/batches/{id}/manual-assignments` | 人工指派或预分配（须填原因），见第 2.12 节 | FR-14 |
| POST | `/admin/admissions/{id}/revoke` | 解除录取（须填原因） | FR-14 |
| POST | `/admin/batches/{id}/participants/{studentId}/exclude`、`/admin/batches/{id}/participants/{studentId}/readmit` | 标记或取消 EXCLUDED（须填原因） | FR-14 |
| POST | `/admin/rounds/{id}/publications` | 发布本轮公示，见第 2.10 节 | FR-06 |
| POST | `/admin/batches/{id}/publications` | 发布最终公示，见第 2.10 节 | FR-06 |
| POST | `/admin/batches/{id}/close` | 结束批次，响应与 `GET /admin/batches/{id}` 相同，见第 2.10 节 | FR-04 |
| GET | `/admin/batches/{id}/results/export` | 导出 .xlsx，见第 2.13 节 | FR-07 |
| GET | `/admin/operation-logs?batchId=&studentNo=&topicId=&page=&size=` | 按批次、学号、题目查询流水，至少给出一个条件；按写入顺序排列。`actor` 为用户名，系统触发时为 null（SYSTEM）；`before`、`after` 为变更前后的状态 | BR-14 |

### 2.3 教师

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| GET / POST | `/teacher/topics?batchId=` | 查询或新增本人在该批次的题目，见第 2.6 节 | FR-08 |
| PUT | `/teacher/topics/{id}` | 修改本人题目（出题与审核期的时间窗内） | FR-08 |
| POST | `/teacher/topics/{id}/submit` | 提交审核 | FR-08 |
| POST | `/teacher/topics/{id}/withdraw` | 撤下本人题目（发布前） | FR-08 |
| GET | `/teacher/applications?batchId=` | 本人题目上的双选申请、本人名额和题目余量，分页；可按题目 `topicId` 和“只看本段可处理的” `decidableOnly` 筛选 | FR-09 |
| GET | `/teacher/admissions?batchId=` | 录取到本人题目的学生（待确认和已生效），含来源；调剂和人工指派的也在其中 | FR-09 |
| POST | `/teacher/applications/{id}/admit` | 录取，返回待确认的录取 | FR-10 |
| POST | `/teacher/applications/{id}/return` | 退回；`reason` 可以不填，填写的学生可见 | FR-10 |
| GET / PUT | `/teacher/profile` | 查询本人资料；维护职称、研究方向和联系方式（整体替换，null 为清空） | §4.4 |

### 2.4 学生

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| GET | `/student/topics`、`/student/topics/{id}` | 已发布且面向本人专业的题目：列表须给出 `batchId`，可按关键字 `keyword`（题目名称或教师姓名）和“仅显示可报” `availableOnly` 筛选；不能报的题目带原因 | FR-11 |
| GET | `/student/applications?batchId=` | 本人在该批次各轮的志愿 | FR-12 |
| POST | `/student/applications` | 提交志愿，可以填写申请理由 | FR-12 |
| PUT | `/student/rounds/{id}/application-order` | 保存志愿顺序：`applicationIds` 须恰好是本人本轮全部 SUBMITTED 的志愿 | FR-12 |
| POST | `/student/applications/{id}/withdraw` | 撤回志愿 | FR-12 |
| GET | `/student/admissions?batchId=` | 本人在该批次的全部录取，新的在前；待确认的带确认阶段的时间和目前不能确认的原因 | FR-13 |
| POST | `/student/admissions/{id}/confirm`、`/student/admissions/{id}/decline` | 确认或拒绝录取 | FR-13 |
| GET | `/student/allocation-result?batchId=` | 本人在已提交（COMMITTED）运行记录中的洗牌序号、分配结果和未命中原因，以及现在的匹配状态；调剂提交前、没有参加调剂时返回 404 | FR-05、§7.8 |
| GET / PUT | `/student/profile` | 查询本人资料；维护个人简介和技能 `profile` | §4.4 |

调剂志愿复用 `/student/applications`，由当前轮次是调剂轮来区分。

学生查询题目、题目详情和志愿的响应都带有 `round`：

- `round` 是最近开始的一轮，含阶段、本阶段的截止时间 `stageEndAt`、K、本人的有效志愿数，以及本人目前不能提交的原因。第一轮开始前为 null，此时题目和志愿的列表为空。
- `round` 和各题目的 `unavailableReason` 是提交志愿时会返回的错误码；有多个原因时，取提交时先校验的一项。`round` 的原因为 STAGE_CLOSED 时，也不能撤回和调整顺序，包括截止时间已过、管理员尚未推进的情况。
- 志愿列表按轮次从新到旧，同一轮按本人的顺序，已撤回的排在最后。撤回会在保存的序号中留下空缺，到填报结束时才规范化；填报期内返回的 `preferenceRank` 是在 SUBMITTED 志愿中的位置。提交、撤回和保存顺序的响应中是保存的序号，页面在写入后重新查询列表。

首页待办没有单独的接口，由各批次现有的查询得出：学生的待确认录取取自 `/student/admissions`，被教师退回的志愿取自 `/student/applications`；教师本段待处理的申请数是 `/teacher/applications?decidableOnly=true` 的 `total`。

教师的申请列表同样带有 `round`：`processedRank` 是本段处理的志愿序号，不在处理分段时为 0；`open` 表示现在能否录取和退回，本段时间已过、管理员尚未推进时为 false。每条申请的 `placeError` 是名额不足时录取会返回的错误码，有余量时为 null。已撤回的志愿和调剂志愿不返回；学生填报期间也可以查看。

创建账号和重置密码的响应为 `{"user": {...}, "password": "..."}`。密码由系统随机生成，只在这个响应中出现一次；每次重置都生成新密码，不作为重复请求处理。

### 2.5 配置轮次与时间窗

`PUT /admin/batches/{id}/rounds` 提交全部轮次的设置，返回与 `GET /admin/batches/{id}` 相同的内容：

- `dualSelectionRounds`：1–3 项，按顺序对应各双选轮，每项为 `preferenceLimit`（K）和 `defaultApplicationLimit`；项数即双选轮数。
- `allocationRound`：调剂轮的 `preferenceLimit`（调剂志愿个数上限）和 `defaultApplicationLimit`，后者为空表示取参与学生人数。
- `stages`：各阶段的时间窗，每项为 `roundNo`（出题与审核期为空）、`stage`、`startAt`、`endAt`，格式与查询结果相同。
  - 不填：沿用现有时间窗；双选轮数或 K 有变化时，由系统重新生成（`docs/design/state-machines.md` 第 7.3 节）。
  - 填写：须与提交的轮数和 K 对应，每个阶段恰好一个时间窗，否则返回 VALIDATION_FAILED。

页面先提交轮数和 K，再在返回的时间窗上逐项调整。修改已冻结的内容返回 STAGE_CLOSED：第一轮填报开始后的双选轮数，已开始的轮次的 K 和默认选报上限，已开始的阶段的时间窗。

### 2.6 教师的题目

`GET /teacher/topics?batchId=` 一次返回“我的题目”页面需要的内容，不分页：

- `editable`：现在能否新增、修改和提交；`topicReview`：出题与审核期的时间窗，批次开始前和题目发布后为空。它不为空时可以撤下题目，时间窗结束后也可以（需求规格 BR-02）。
- `quota`、`quotaOccupied`：本人的名额与已占用；`validCapacitySum`：待审核和已通过的题目的容量之和（BR-07）。
- `majors`：参与学生的专业，供选择面向专业。
- `topics`：本人的题目，含全部字段和审核意见；已撤下的题目不返回（决策 0013 第 6 条）。

新增和修改的请求体相同，修改时整体替换内容：

- 只有 `title` 必填。其余文本在提交审核时须已填写，待审核和已通过的题目修改时也是如此，否则返回 VALIDATION_FAILED。
- `capacity` 不填为 1；`eligibleMajorIds` 不填为当时全部参与学生的专业，保存为具体的专业。空列表、重复或不存在的专业返回 VALIDATION_FAILED；批次还没有参与学生时必须填写。

在该批次没有教师名额记录的教师不属于该批次（决策 0019 第 5 条），以上接口都返回 ACCESS_DENIED。

### 2.7 名额、配额与选报上限

| 路径 | 请求体 |
| --- | --- |
| `/admin/batches/{id}/teacher-quotas` | `{"quotas": [{"teacherId", "capacity"}]}` |
| `/admin/topics/{id}/capacity` | `{"capacity"}` |
| `/admin/topics/{id}/major-quotas` | `{"overrides": [{"majorId", "overrideQuota"}], "reason"}`；`overrideQuota` 为空表示取消覆盖，回到计算配额；没有列出的专业不变 |
| `/admin/rounds/{id}/topic-limits` | `{"limits": [{"topicId", "applicationLimit"}]}` |

- 列表整份成功或整份失败。某一项不满足时，`errors[]` 用 `quotas[2].capacity` 这样的位置指出全部不满足的项；同一对象在列表中重复出现返回 VALIDATION_FAILED。这适用于各错误码，不限于 VALIDATION_FAILED。
- 批次有进行中的轮次时，调减返回 STAGE_CLOSED。专业配额按有效配额的变化判断：取消覆盖后有效配额变小，也是调减。选报上限在该轮开始后不能修改。提交的值与现值相同时不作检查，也不写入。
- 选报上限只用于已通过的题目，其他状态返回 INVALID_STATE_TRANSITION；专业配额同样如此。
- 响应为修改后的现状：两个批量接口返回所列教师或题目的数据，题目的两个接口返回与 `GET /admin/topics/{id}/quotas` 相同的内容。
- 供需统计与推进时的供需检查用同一份计算（`QuotaOverviewService.getSupply`）：未匹配人数计没有匹配也没有退出的学生：UNMATCHED，方案冻结期间的 ALLOCATING，调剂结束后待指派的 MANUAL；推进和冻结前检查时只有 UNMATCHED。题目只计已通过的。

### 2.8 导入文件

请求为 `multipart/form-data`，文件的字段名为 `file`；按扩展名区分 .xlsx（读取第一个工作表）和 .csv（UTF-8，可带 BOM）。

| 导入 | 必有的列 | 可选的列 |
| --- | --- | --- |
| 学生 | 学号、姓名、专业、班级 | — |
| 教师 | 工号、姓名 | 职称、研究方向 |
| 参与名单 | 学号 | — |

- 第 1 行为表头，列的顺序不限，其他列忽略；整行为空的行跳过。单元格去掉首尾空白，数字按 Excel 显示的内容读取。
- 学号、工号只能包含字母、数字、`-` 和 `_`，最多 50 个字符；与专业名称一样，比较时不区分大小写。
- 一个文件最多 5000 行、2 MB。文件过大返回 400 VALIDATION_FAILED，其余问题返回 400 IMPORT_INVALID，一次列出全部错误。`errors[]` 的每项为 `row`（行号，与 Excel 一致）、`field`（列名）和 `reason`；文件级错误没有 `row`，其他错误码的 `errors[]` 也没有 `row`。
- 导入人员的响应为 `{"created": 1, "updated": 0, "unchanged": 0, "accounts": [{"username": "...", "name": "...", "password": "..."}]}`。`updated` 只计内容有变化的人员，`accounts` 是新建立的账号，密码只在这个响应中出现一次。
- 导入参与名单的响应为 `{"added": 1, "unchanged": 0}`。已在名单中的学生保持不变，计入 `unchanged`；学号须已在系统中。

### 2.9 推进阶段

`{id}` 是推进后所在的轮次，也就是第一个还没有关闭的轮次。调剂轮只有填报开始和填报结束用推进接口，之后的阶段由冻结、提交和作废改变（第 2.11 节）。

- 请求体为 `{"currentStage": {"roundNo": null, "stage": "TOPIC_REVIEW"}, "confirmationReason": null}`。`currentStage` 是页面上显示的当前阶段，格式与查询批次的结果相同；与实际不符时返回 INVALID_STATE_TRANSITION，同一管理员的重复请求返回当前数据。响应与 `GET /admin/batches/{id}` 相同。
- 每次推进先核对数据，不一致时返回 RECONCILIATION_FAILED，`errors[]` 列出核对项和相关 ID。
- 一轮开始前做供需检查，`errors[]` 逐项列出“可录名额 / 未匹配人数”。第一轮总量不足返回 SUPPLY_INSUFFICIENT，不能继续；单个专业不足，以及之后各轮的总量不足，返回 CONFIRMATION_REQUIRED，填写 `confirmationReason` 后可以继续。空白的原因返回 VALIDATION_FAILED。
- 预览返回将撤下的题目数、将退回的申请数、将取消的逾期录取数，以及一轮开始前的供需；与推进时用同一份计算。
- 确认阶段推进到关闭即结算。这是最后一个双选轮、且没有未匹配的学生时，调剂轮同时被跳过，返回的当前阶段是调剂轮的 SKIPPED。

延长当前阶段的请求体为 `{"stage": {"roundNo": 1, "stage": "FILLING"}, "endAt": "...", "reason": "..."}`。`stage` 是页面上显示的当前阶段，不是当前阶段或没有截止时间时返回 INVALID_STATE_TRANSITION；`endAt` 须晚于原来的截止时间和现在的时间，否则返回 VALIDATION_FAILED，与现有的截止时间相同时不写入。之后各阶段顺延同样的时长。响应与 `GET /admin/batches/{id}` 相同。阶段不用单独的标识，因为保存轮次设置会重新生成各时间窗。

### 2.10 公示

- 双选轮结算后可以发布，之前返回 STAGE_CLOSED；调剂轮返回 INVALID_STATE_TRANSITION，它的结果在最终公示中发布。
- 内容为本轮产生、发布时仍生效的双选录取，按学号排序；每项为学号、姓名、录取时的专业、班级、题目、指导教师、来源和轮次。内容保存为快照，不随之后的修改变化。
- 版本号在每一轮内从 1 开始。结果与最新版本相同时不产生新版本：同一管理员得到现有的公示，其他管理员得到 INVALID_STATE_TRANSITION。
- 最终公示在调剂轮关闭、且参与学生都为 MATCHED 或 EXCLUDED 后可以发布，之前返回 INVALID_STATE_TRANSITION。内容为全部生效的录取；`allocationRuns` 为调剂运行次数，轮次公示中为 null。
- 公示的 `source` 为 DUAL_SELECTION、ALLOCATION、MANUAL 或 PRE_ASSIGNED：调剂不区分志愿命中和随机分配，因为志愿不公开。`roundNo` 只在来源为双选时有值。
- 结束批次要求最新的最终公示在最后一次录取变更之后发布，否则返回 INVALID_STATE_TRANSITION。录取改动后又改回原样时，内容虽然相同，仍会产生新版本。批次结束后重复请求返回 STAGE_CLOSED。

### 2.11 调剂

- 冻结的请求体为 `{"confirmationReason": null}`。供需不足时返回 CONFIRMATION_REQUIRED，`errors[]` 与推进时相同，填写原因后可以继续。响应为运行记录；同一管理员重复冻结得到同一条记录。请求中没有种子，种子由服务端生成。
- 提交的请求体为 `{"runId": 1}`，即页面上显示的方案。本轮 PLANNED 的运行记录不是这一条时（其他管理员已作废并重新冻结），返回 INVALID_STATE_TRANSITION，避免提交没有看过的方案。数据与快照不一致时，运行记录由系统作废，请求返回 ALLOCATION_SNAPSHOT_MISMATCH；这是唯一一种返回错误而数据有变化的情形，页面须重新加载。
- 作废的请求体为 `{"reason": "..."}`。冻结、提交和作废的响应都是运行记录。
- 运行记录的 `triggeredBy`、`committedBy`、`voidedBy` 为管理员的用户名；系统作废时 `voidedBy` 为 null。
- 明细按处理顺序排列。`matchType` 为 ALLOCATION_PREFERENCE、ALLOCATION_RANDOM 或 UNASSIGNED；`preferenceMisses` 按志愿顺序列出未命中的志愿和原因（TOPIC_FULL、MAJOR_QUOTA_FULL、NOT_ASSIGNABLE）；随机分配的 `candidateCount` 为候选数，`drawnIndex` 为抽中的位置，从 0 起。`changed` 表示提交后被管理员修改过。
- 复核的响应为 `{"problem": null, "changed": 0}`。`problem` 是第一处不符的说明，一致时为 null；人工修改只计入 `changed`，不是不符。

### 2.12 人工兜底

- 人工兜底名单就是参与名单中 `matchStatus=MANUAL` 的学生（`GET /admin/batches/{id}/participants`），不另设接口。
- 可选的题目为已通过、面向该生专业的全部题目，有余量的在前。`topicPlaces`、`majorPlaces`、`teacherPlaces` 是三层余量，都不小于 1 才能指派；`ruledOut` 表示该题在该生的排除名单中。
- 指派的请求体为 `{"studentId": 1, "topicId": 2, "reason": "...", "exclusionConfirmed": false}`，成功返回 201。第一轮填报开始前为预分配（来源 PRE_ASSIGNED），调剂轮关闭后为人工指派（来源 MANUAL），其他时候返回 STAGE_CLOSED。
- 题目在排除名单中、`exclusionConfirmed` 不为 true 时，返回 CONFIRMATION_REQUIRED，`errors[]` 说明原因；其他条件都满足时才返回这个警告。
- 解除、标记和取消 EXCLUDED 的请求体为 `{"reason": "..."}`；重复请求按同一操作者的重放处理。

### 2.13 导出结果

- 调剂轮提交或跳过之后可以导出，之前返回 STAGE_CLOSED；批次结束后仍可以导出。每次导出写入一条流水，记录两个工作表的人数。
- 文件名为 `results-{批次 ID}.xlsx`。“已匹配”为导出时生效的录取：学号、姓名、专业、班级、题目、教师工号、指导教师、来源、确认方式、确认或生效时间（业务时区）；专业为录取时的专业。“未解决”为 MANUAL 和 EXCLUDED 的学生：学号、姓名、专业、班级、状态。
- 单元格都是文本，用户输入的内容不会被当作公式。

## 3. 错误、时间与分页格式

错误体、错误码和 HTTP 状态见需求规格 §9；时间格式见 ADR 0003。

## 4. 分页

返回列表且条数会增长的接口在服务端分页，统一使用 `common/web` 的 `PageQuery` 和 `PageResult`：

- 查询参数 `page` 从 1 起，默认 1；`size` 为每页条数，默认 20，取值 1–100。超出范围返回 400 VALIDATION_FAILED。
- 响应为 `{"items": [...], "total": 123}`，`total` 是全部页的总条数。页码超出末页时 `items` 为空数组。

## 5. 接口文档

- `OpenApiConfig` 在 springdoc 生成的内容上补充两部分：由安全过滤器处理的登录和退出；所有接口共用的错误响应。
- 错误响应的状态码按规则添加，不逐个接口标注：

| 状态码 | 添加到 |
| --- | --- |
| 401、500 | 所有接口 |
| 400 | 有参数或请求体的接口 |
| 403 | 角色区域内的接口、公示查询和所有写接口（CSRF） |
| 404 | 路径中有标识的接口、本人的调剂结果和所有写接口 |
| 409 | 所有写接口、导出结果和推进的预览 |
| 429 | 学生提交、撤回和排序志愿的接口 |

- 登录和退出不按此表，单独列出：登录为 400、401、403、429、500，退出为 403、500。
- 以 `Response` 结尾的 record 是响应对象，文档把它的全部字段标为必有；可能为 null 的字段加 `@Nullable`。请求对象的必填字段由 `@NotNull` 等校验注解决定。
- 查询条件用 record 接收时，在类型上标注 `@ParameterObject`，文档才会把各字段列为单独的查询参数。
- `docs/api/openapi.json` 由 `OpenApiDocumentTests` 写出和比对，前端类型由 `npm run generate:api` 生成，命令见 `README.md`。
