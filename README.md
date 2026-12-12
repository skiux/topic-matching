# 选题双选与调剂系统（topic-matching）

本科毕业设计选题的师生双选、轮次流转、调剂与人工兜底系统。一人开发的练手项目，按企业规范流程推进。

## 文档

- 需求规格：[选题双选与调剂系统-需求分析.md](选题双选与调剂系统-需求分析.md)（v1.2；M0 结束时迁移为 `docs/requirements/srs.md` 并升为 v2.0）
- 需求评审意见：[docs/requirements/review-v1.2.md](docs/requirements/review-v1.2.md)
- 开发流程与计划：[docs/development-plan.md](docs/development-plan.md)
- 项目初始化方案：[docs/project-setup.md](docs/project-setup.md)

## 当前状态

M0（需求基线）进行中；M1 的工程骨架与 M0 并行推进。

## 本地开发

环境：Eclipse Temurin 17、MySQL 8.4（Homebrew）、Node.js 24（见 `.nvmrc`）。本机不需要 Docker，也不需要单独安装 Maven，后端使用 Maven Wrapper（`./mvnw`）。

1. 准备数据库（只需一次）：

   ```bash
   brew services start mysql@8.4
   mysql -uroot < db/local/create-databases.sql
   ```

   脚本会创建开发库 `topic_matching_dev`、测试库 `topic_matching_test`，以及只用于本机的账号 `topic_matching`（密码同名）。如果 root 设置过密码，改用 `mysql -uroot -p`。

2. 启动后端（默认使用 dev profile，连接开发库）：

   ```bash
   cd backend
   ./mvnw spring-boot:run
   ```

   如果 `./mvnw` 报告 `JAVA_HOME` 无效，先执行 `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`。

3. 启动前端（开发服务器把 `/api` 代理到 `http://127.0.0.1:8080`）：

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

## 测试

- 后端：`cd backend && ./mvnw verify`。集成测试连接本机的 `topic_matching_test`，启动时先清空再迁移；库名不以 `_test` 结尾时拒绝清空。
- 前端：`cd frontend && npm run check:lint && npm run type-check && npm run test:unit -- --run && npm run build-only`。
- CI：GitHub Actions 在推送到 main 和每个 PR 上运行，配置见 `.github/workflows/ci.yml`。CI 用容器启动 `mysql:8.4.13`，挂载 `deploy/mysql/conf.d/` 中的配置。
