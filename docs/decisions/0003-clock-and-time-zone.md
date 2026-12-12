# 0003 时钟与时区

- 状态：已接受
- 日期：2026-12-12
- 类型：技术
- 关联：DAT-10、ENG-06

## 背景

各阶段的时间窗（填报、处理、确认的起止时间）是核心业务规则。三个环境的时区各不相同：

- 开发机在 UTC-8；
- GitHub Actions 的 runner 在 UTC；
- 用户在 UTC+8。

`LocalDateTime` 用错一处，就可能让整段时间窗偏移 8 小时，而且只在特定环境下才出现。

## 决策

1. **时钟**：唯一的时钟来源是应用服务器。注入 `java.time.Clock`，业务代码不直接调用 `now()`；测试使用固定时钟或可调时钟。
2. **存储**：
   - 时间列用 `DATETIME(3)`，统一存 UTC。
   - 数据库会话时区固定为 UTC，Connector/J 设置 `connectionTimeZone=UTC`、`forceConnectionTimeZoneToSession=true`、`preserveInstants=true`。
3. **Java 类型**：表示时刻的字段用 `Instant`，需要偏移时用 `OffsetDateTime`；不用 `LocalDateTime` 表示时刻。
4. **接口**：
   - 时刻一律用带偏移的 ISO-8601 字符串，例如 `2026-12-20T01:00:00Z`。
   - 后端用 `Instant` 或 `OffsetDateTime` 接收。用 `LocalDateTime` 接收带 `Z` 的字符串时，Jackson 会丢掉 `Z`、按本地时间解析。
5. **业务时区**：业务时区为 `Asia/Shanghai`，配置项为 `app.business-zone`。它用于界面显示、把管理员输入的“某日 9:00”换算为时刻，以及按天的边界计算。前端用 Day.js 的 utc 和 timezone 插件，按业务时区显示和解析，不依赖浏览器所在时区；Element Plus 日期组件的 `value-format` 用 Day.js 记号。
6. **运行环境**：
   - JVM 默认时区在所有环境都固定为 UTC：测试 JVM、IDE 运行配置和 Dockerfile 都加 `-Duser.timezone=UTC`。
   - 容器设置 `TZ=UTC`；MySQL 设置 `default-time-zone='+00:00'`。
   - 即便如此，业务代码也不得依赖 JVM 默认时区。

## 后果

- 数据库里看到的是 UTC 时间，人工查询时要换算为北京时间（+8 小时）。
- 本机、CI、生产的行为一致，时间窗测试的结果不随运行环境变化。
- 每个接收或返回时间的接口都要遵守第 4 条，PR 自查清单中加一项检查。
