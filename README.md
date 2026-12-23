# 选题双选与调剂系统（topic-matching）

本科毕业设计选题的师生双选、轮次流转、调剂与人工兜底系统。一人开发的练手项目，按企业规范流程推进。

## 文档

- 需求规格：[docs/requirements/srs.md](docs/requirements/srs.md)（v2.0 需求基线；v1.2 见 tag `req-v1.2`）
- 规则参数表：[docs/requirements/rule-parameters.md](docs/requirements/rule-parameters.md)
- 决策记录：[docs/decisions/](docs/decisions/README.md)
- 设计文档：[docs/design/](docs/design/)
- 接口文档：[docs/api/openapi.json](docs/api/openapi.json)，由代码生成
- 部署与运维：[docs/ops/deployment.md](docs/ops/deployment.md)，包括备份、恢复和升级
- 验收用例追踪表：[docs/requirements/traceability.md](docs/requirements/traceability.md)，由 `scripts/traceability.py` 生成
- 需求评审意见：[docs/requirements/review-v1.2.md](docs/requirements/review-v1.2.md)
- 开发流程与计划：[docs/development-plan.md](docs/development-plan.md)
- 项目初始化方案：[docs/project-setup.md](docs/project-setup.md)

## 当前状态

M0（需求基线）、M1（最小端到端链路）、M2（核心风险验证）、M3（批次、人员、名额与题目）和 M4（双选与轮次流转）已完成，见 tag `req-v2.0`、`v0.1.0`、`v0.2.0`、`v0.3.0`、`v0.4.0` 和 [CHANGELOG.md](CHANGELOG.md)。接下来是 M5（调剂、人工兜底与最终结果），任务见 GitHub 的 [M5 里程碑](https://github.com/skiux/topic-matching/milestone/6)。

## 本地开发

环境：Eclipse Temurin 17、MySQL 8.4（Homebrew）、Node.js 24（见 `.nvmrc`）。本机不需要 Docker，也不需要单独安装 Maven，后端使用 Maven Wrapper（`./mvnw`）。`./mvnw` 使用 `JAVA_HOME` 指向的 JDK；如果它无效，先执行 `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`。

1. 准备数据库（只需一次）：

   ```bash
   brew services start mysql@8.4
   export PATH="$(brew --prefix mysql@8.4)/bin:$PATH"
   mysql -uroot < db/local/create-databases.sql
   ```

   `mysql@8.4` 是 keg-only 包，客户端默认不在 PATH 中，所以第二行先把它加进来。脚本会创建开发库 `topic_matching_dev`、测试库 `topic_matching_test`，以及只用于本机的账号 `topic_matching`（密码同名）。如果 root 设置过密码，改用 `mysql -uroot -p`。

2. 启动后端（`spring-boot:run` 使用 dev profile，连接开发库）：

   ```bash
   cd backend
   ./mvnw spring-boot:run
   ```

   dev profile 启动时会补建三个开发账号：`admin`（管理员）、`teacher`（教师）、`student`（学生），密码都是 `dev-password`（见 `application-dev.yaml`）。其他 profile 不创建它们。

   接口文档页面在 `http://localhost:8080/swagger-ui/index.html`，须先在前端 `http://localhost:5173` 登录；生产环境不提供。

   应用没有默认 profile，不指定就会在启动时报错，以免误用本机配置。在 IntelliJ IDEA 中运行时，在运行配置里把 Active profiles 设为 `dev`，VM options 填 `-Duser.timezone=UTC -Dfile.encoding=UTF-8 -Duser.language=zh -Duser.country=CN`（与 `./mvnw spring-boot:run` 一致）。

3. 启动前端（开发服务器把 `/api` 代理到 `http://127.0.0.1:8080`）：

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

## 测试

- 后端：`cd backend && ./mvnw verify`。测试默认使用 test profile，连接本机的 `topic_matching_test`，启动时先清空再迁移；要清空的库名不以 `_test` 结尾时拒绝执行。
  - 覆盖率报告在 `backend/target/site/jacoco/index.html`；只有 admission、allocation 包设了门槛（行覆盖 80%）。
  - 并发测试（标签 `concurrency`）默认各执行 1 次。重复执行：`./mvnw test -Dgroups=concurrency -Dconcurrency.repetitions=50`，或在 GitHub 上手动运行 workflow “Concurrency”。
- 前端：`cd frontend && npm run check:api && npm run check:lint && npm run check:format && npm run type-check && npm run test:unit -- --run && npm run build-only`，与 CI 的检查相同。
- 接口文档：`docs/api/openapi.json` 由后端代码生成，前端类型 `frontend/src/api/schema.d.ts` 由它生成；两者过期时测试或检查失败。修改接口后重新生成：

  ```bash
  (cd backend && ./mvnw test -Dtest=OpenApiDocumentTests -Dopenapi.write=true)
  (cd frontend && npm run generate:api)
  ```

- 静态规则：`python3 scripts/check-rules.py`，`.vue` 中使用 `v-html`、MyBatis SQL 中出现白名单以外的 `${}`、Compose 文件发布 MySQL 端口时失败（决策 0019 第 9 条）。
- CI：GitHub Actions 在推送到 main 和每个 PR 上运行，配置见 `.github/workflows/ci.yml`。CI 用容器启动 `mysql:8.4.13`，挂载 `deploy/mysql/conf.d/` 中的配置。
- 部署配置：CI 的 Deployment job 用 `deploy/docker-compose.yml` 构建并启动整套服务，再运行 `deploy/smoke-test.sh`。这个脚本也可以在服务器上手动运行，用法见文件开头。
