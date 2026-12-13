# 决策记录

技术决策（ADR）和业务决策（对应需求文档的 Q-xx）放在同一目录，统一编号。

- 文件名：`NNNN-简短英文描述.md`，编号只增不改。业务决策在描述中带上 Q 编号，例如 `0006-q01-reserve-quota-on-admit.md`。
- 格式：见 [template.md](template.md)，不超过一页。
- 什么时候写：选择难以撤销，或影响多个模块时。
- 已接受的记录不再修改；要推翻时写一份新记录，并把旧记录的状态改为“被 NNNN 取代”。

## 索引

| 编号 | 标题 | 类型 | 状态 |
| --- | --- | --- | --- |
| [0001](0001-version-baseline.md) | 版本基线 | 技术 | 已接受 |
| [0002](0002-authentication.md) | 认证方案：服务端会话 + CSRF | 技术 | 已接受 |
| [0003](0003-clock-and-time-zone.md) | 时钟与时区 | 技术 | 已接受 |
| [0004](0004-transaction-isolation.md) | 事务隔离级别：READ COMMITTED | 技术 | 已接受 |
| [0005](0005-migrations-and-test-database.md) | 数据库迁移、集成测试数据库与单仓库 | 技术 | 已接受 |
| [0006](0006-q01-q02-q04-q09-admission-rules.md) | 录取、拒绝与撤销规则（Q-01、Q-02、Q-04、Q-09） | 业务 | 已接受 |
| [0007](0007-q03-major-quota.md) | 专业配额与面向专业（Q-03） | 业务 | 已接受 |
| [0008](0008-q05-q06-q07-preferences-and-processing.md) | 志愿填报、计数与分段处理（Q-05、Q-06、Q-07） | 业务 | 已接受 |
| [0009](0009-q08-allocation-preferences.md) | 调剂志愿与排除规则（Q-08） | 业务 | 已接受 |
| [0010](0010-q13-allocation-execution.md) | 调剂的执行控制与随机种子（Q-13） | 业务 | 已接受，M5 前可修订 |
| [0011](0011-q10-lifecycle.md) | 批次、轮次与阶段的生命周期（Q-10） | 业务 | 已接受 |
| [0012](0012-q11-manual-fallback.md) | 人工兜底（Q-11） | 业务 | 已接受 |
| [0013](0013-q12-topic-changes-and-capacity.md) | 题目变更、撤题与容量调整（Q-12） | 业务 | 已接受，M3 前可修订 |
| [0014](0014-q14-people-and-accounts.md) | 人员、参与名单与账号（Q-14） | 业务 | 已接受 |
| [0015](0015-q15-publication-and-export.md) | 公示与导出（Q-15） | 业务 | 已接受，M5 前可修订 |
| [0016](0016-q16-performance-acceptance.md) | 性能验收口径（Q-16） | 业务 | 已接受，M6 前可修订 |
| [0017](0017-q17-topic-list-display.md) | 题目列表的展示（Q-17） | 业务 | 已接受，M3 前可修订 |
| [0018](0018-scope-boundaries.md) | 本期范围边界 | 业务 | 已接受 |

规则参数的默认值、取值范围和冻结时点汇总在 [规则参数表](../requirements/rule-parameters.md)。
