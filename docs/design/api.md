# 页面与接口设计

> 状态：初版（2026-12-20）。由需求文档 v1.2 §9.1、§9.2 迁出，按评审意见第 10 节第 9 项和决策记录补充接口。不是最终契约：M3 起以 springdoc 导出的 `docs/api/openapi.json` 为准。
> 依据：需求规格 §4、§9；`docs/design/architecture.md` 第 5 节的命名约定。

## 1. 页面

| 角色 | 页面 |
| --- | --- |
| 公共 | 登录、当前批次与阶段提示、首页待办卡片；地址不存在或属于其他角色时，转到本角色首页 |
| 管理员 | 人员导入与参与名单、批次与阶段管理、名额与专业配额、题目审核、轮次推进与统计（含影响预览和供需检查）、调剂（冻结、预览、提交、作废）、人工兜底、公示与导出、业务流水查询 |
| 教师 | 我的题目、本段待处理申请、录取与退回、本人名额与结果、个人资料 |
| 学生 | 可选题目列表与详情、我的志愿（填报、排序、撤回）、调剂志愿、录取结果（确认、拒绝）、公示查询、个人资料 |

页面显示当前阶段、截止时间、剩余名额和不可操作的原因；最终权限和规则由服务端保证。

## 2. 接口草案

统一前缀 `/api`；`{id}` 为资源标识。状态迁移用 `POST .../{id}/<动作>`。

### 2.1 认证与公共

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| POST | `/auth/login` | 表单登录，返回 JSON | ADR 0002 |
| GET | `/auth/me` | 当前用户；未登录返回 401 并下发 CSRF cookie | ADR 0002 |
| POST | `/auth/logout` | 退出，返回 204 | ADR 0002 |
| GET | `/batches` | 有权访问的批次 | 支撑能力 |
| GET | `/publications` | 授权范围内已发布的公示 | FR-06 |

### 2.2 管理员

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| POST | `/admin/imports/students`、`/admin/imports/teachers` | 导入人员（整份校验） | FR-15 |
| POST | `/admin/users` | 创建管理员账号（学生和教师的账号随导入建立） | FR-15 |
| POST | `/admin/users/{id}/reset-password` | 重置密码 | FR-15 |
| POST | `/admin/users/{id}/disable` | 停用账号 | FR-15 |
| POST | `/admin/students/{id}/correct-major` | 更正人员的专业（须填原因），不改变参与名单中的专业快照 | FR-15 |
| POST | `/admin/batches/{id}/participants/import` | 导入参与名单 | FR-15 |
| POST | `/admin/batches/{id}/participants` | 补充参与学生（须填原因） | FR-15 |
| POST | `/admin/batches/{id}/participants/{studentId}/correct-major` | 更正专业快照（须填原因） | FR-15 |
| DELETE | `/admin/batches/{id}/participants/{studentId}` | 从参与名单删除学生（只限第一轮填报开始前） | FR-15 |
| POST | `/admin/batches` | 创建批次（按模板生成轮次和阶段） | FR-01 |
| POST | `/admin/batches/{id}/start` | 启动批次（校验批次结构和时间窗） | FR-01 |
| PUT | `/admin/batches/{id}/rounds` | 配置轮次、K 和时间窗 | FR-01 |
| PUT | `/admin/batches/{id}/teacher-quotas` | 配置教师名额 | FR-02 |
| PUT | `/admin/rounds/{id}/topic-limits` | 配置选报上限 | FR-02 |
| PUT | `/admin/topics/{id}/capacity` | 调整题目容量（发布后只限管理员） | FR-02 |
| PUT | `/admin/topics/{id}/major-quotas` | 覆盖专业配额（须填原因） | FR-02 |
| GET | `/admin/topics` | 查询题目 | FR-03 |
| POST | `/admin/topics/{id}/review` | 审核通过或退回，可填审核意见 | FR-03 |
| POST | `/admin/topics/{id}/withdraw` | 管理员撤题 | FR-08、决策 0013 |
| GET | `/admin/rounds/{id}/advance-preview` | 推进前的影响预览与供需检查 | FR-04 |
| POST | `/admin/rounds/{id}/advance` | 推进阶段；警告须带确认和原因 | FR-04 |
| POST | `/admin/stages/{id}/extend` | 延长阶段（须填原因） | FR-04 |
| GET | `/admin/rounds/{id}/statistics` | 匹配与余量统计 | FR-04 |
| POST | `/admin/rounds/{id}/allocation/freeze` | 冻结并生成方案 | FR-05 |
| GET | `/admin/allocation-runs/{id}` | 查看方案（预览）与明细 | FR-05 |
| POST | `/admin/rounds/{id}/allocation/commit` | 提交该调剂轮 PLANNED 的运行记录 | FR-05 |
| POST | `/admin/allocation-runs/{id}/void` | 作废方案（须填原因） | FR-05 |
| GET | `/admin/batches/{id}/manual-pool` | 人工兜底名单 | FR-14 |
| POST | `/admin/batches/{id}/manual-assignments` | 人工指派或预分配（须填原因） | FR-14 |
| POST | `/admin/admissions/{id}/revoke` | 解除录取（须填原因） | FR-14 |
| POST | `/admin/batches/{id}/participants/{studentId}/exclude`、`/admin/batches/{id}/participants/{studentId}/unexclude` | 标记或取消 EXCLUDED（须填原因） | FR-14 |
| POST | `/admin/rounds/{id}/publications` | 发布本轮公示 | FR-06 |
| POST | `/admin/batches/{id}/publications` | 发布最终公示 | FR-06 |
| POST | `/admin/batches/{id}/close` | 结束批次 | FR-04 |
| GET | `/admin/batches/{id}/results/export` | 导出 .xlsx | FR-07 |
| GET | `/admin/operation-logs` | 按学生、题目、批次查询流水 | BR-14 |

### 2.3 教师

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| GET / POST | `/teacher/topics` | 查询或新增本人题目 | FR-08 |
| PUT | `/teacher/topics/{id}` | 修改本人题目（发布前） | FR-08 |
| POST | `/teacher/topics/{id}/submit` | 提交审核 | FR-08 |
| POST | `/teacher/topics/{id}/withdraw` | 撤下本人题目（发布前） | FR-08 |
| GET | `/teacher/applications` | 本段可处理的申请 | FR-09 |
| POST | `/teacher/applications/{id}/admit` | 录取 | FR-10 |
| POST | `/teacher/applications/{id}/return` | 退回（可填理由） | FR-10 |
| PUT | `/teacher/profile` | 维护联系方式、职称、研究方向 | §4.4 |

### 2.4 学生

| 方法 | 路径 | 用途 | 对应 |
| --- | --- | --- | --- |
| GET | `/student/topics`、`/student/topics/{id}` | 题目列表与详情 | FR-11 |
| GET / POST | `/student/applications` | 查询或提交志愿 | FR-12 |
| PUT | `/student/rounds/{id}/application-order` | 保存志愿顺序 | FR-12 |
| POST | `/student/applications/{id}/withdraw` | 撤回志愿 | FR-12 |
| GET | `/student/admissions` | 本人录取结果 | FR-13 |
| POST | `/student/admissions/{id}/confirm`、`/student/admissions/{id}/decline` | 确认或拒绝录取 | FR-13 |
| GET | `/student/allocation-result` | 本人在已提交（COMMITTED）运行记录中的洗牌序号、分配结果和未命中原因；调剂提交前返回 404 | FR-05、§7.8 |
| PUT | `/student/profile` | 维护个人简介和技能 | §4.4 |

调剂志愿复用 `/student/applications`，由当前轮次是调剂轮来区分。

## 3. 错误与时间格式

错误体、错误码和 HTTP 状态见需求规格 §9；时间格式见 ADR 0003。
