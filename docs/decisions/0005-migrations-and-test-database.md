# 0005 数据库迁移、集成测试数据库与单仓库

- 状态：已接受
- 日期：2026-12-12
- 类型：技术
- 关联：ENG-05、ENG-08；开发计划第 5 节；`docs/project-setup.md` 第 4 节

## 背景

并发与锁的正确性只能在真实的 InnoDB 上验证（ENG-05）。开发者决定本机不装 Docker，只在服务器和 CI 上使用 Docker，因此原计划的 Testcontainers 在本机不可用。

## 考虑过的方案

- Testcontainers：每次测试运行都有全新的数据库，但本机没有 Docker。
- 让测试连接服务器上的 Docker：测试会和线上环境混在一起，还要把 Docker 守护进程暴露到网络上，不采用。
- H2 等内存库：锁、隔离级别和错误码都与 InnoDB 不同，不采用。

## 决策

1. **迁移**：表结构只通过 Flyway 版本化迁移修改，文件放在 `db/migration/V<n>__<描述>.sql`，已合并的脚本不再修改。每张表显式声明 `ENGINE=InnoDB`、utf8mb4 和排序规则；表名、列名用小写 snake_case。
2. **集成测试数据库**：集成测试连接外部 MySQL。
   - 本机：连接 Homebrew 安装的 MySQL 8.4，测试库为 `topic_matching_test`。
   - CI：checkout 之后，在 runner 上用 `docker run` 启动同一补丁版本的 mysql 镜像，并挂载 `deploy/mysql/conf.d/` 中的配置文件。
   - test profile 的连接信息从 `TEST_DB_URL`、`TEST_DB_USERNAME`、`TEST_DB_PASSWORD` 读取，默认指向本机测试库。
3. **会话级设置**：应用在每个连接上设置时区、`sql_mode` 和锁等待超时，所以本机 MySQL 的服务器配置不必改动。服务器级的设置（字符集默认值、死锁日志）写在 `deploy/mysql/conf.d/` 中，供 CI 和生产使用。
4. **每次测试从空库开始**：
   - 只在 test profile 允许 Flyway clean。
   - clean 之前检查当前库名，必须以 `_test` 结尾。
   - 并发测试会提交真实数据，由测试自己清理。
5. **单仓库**：`backend/`、`frontend/`、`deploy/`、`docs/` 放在同一个 git 仓库，统一 CI 和版本标签。

## 后果

- 本机测试共用一个 MySQL 实例，测试之间需要清理数据，也不能在同一个库上并行运行测试。
- 本机、CI、生产的 MySQL 版本需要人工保持一致：镜像标签集中在 CI 配置和 `deploy/` 中，升级时一起改。
- 开发者执行 `./mvnw verify` 之前，本机 MySQL 必须已经启动，并建好测试库和账号（见 README）。
