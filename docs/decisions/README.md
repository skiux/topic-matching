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
