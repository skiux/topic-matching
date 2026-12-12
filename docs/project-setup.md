# 项目初始化方案

> 依据：`docs/development-plan.md` 的 M1；`docs/requirements/review-v1.2.md` 第 8 节（版本基线）。
> 编制日期：2026-12-11
> 前提：JDK 17；开发机为 macOS（Apple silicon），本机不装 Docker；服务器上用 Docker Compose 部署。

## 1. 结论：不改旧模板，重新初始化

后端用 Spring Initializr 生成，前端用 create-vue 生成。旧模板 `comm-java/` 只作参考：少数约定和类型设计按第 6 节重写，不复制文件（`lombok.config` 的两行设置除外）。

理由：

1. **基线太旧**：JDK 8、Spring Boot 2.3.12、Spring Cloud Hoxton.SR12、Spring Cloud Alibaba 2.2.8，代码全部使用 `javax.*`。
2. **架构不同**：模板是 Nacos + Gateway + OAuth2 授权服务器 + JWT 的微服务脚手架，还依赖 MyBatis-Plus、Knife4j、Redis、FastDFS、EasyExcel。本项目是单体应用，用服务端会话 + CSRF，上述组件都不使用。
3. **本机无法构建**：模板依赖私有 Maven 仓库里的 `com.zeroone.star` SNAPSHOT 构件，Maven Central 上没有；Boot 2.3 搭配 Lombok 1.18.20 也不能在 JDK 17 上运行。没有能编译通过的起点，就无法一步步升级。
4. **含密钥和凭据**：
   - `comm-oauth2/README.md` 里印着 RSA 私钥，`jwt.jks`、`jwt.jks.old`、`jwt.pfx` 是密钥库。这对密钥已经公开，不能再使用。
   - `settings.xml` 里有私有仓库账号。如果这个账号是你本人的，应当吊销或改密。
   - 根 README 的配置示例、两个模块 POM 的插件配置、`comm-common` 的 `config/application.yaml` 里有密码和 OAuth2 client secret。

工作量估计（不含本机准备）：

| 做法 | 工时 | 说明 |
| --- | --- | --- |
| 在模板上改 | 18–28h | 118 个文件（不含 .DS_Store 和 .idea）中要删掉 100 个左右，保留的也都要重写，还要清理密钥 |
| 重新初始化，按清单借鉴 | 9–12h | 大部分本来就是 M1 的工作 |
| 重新初始化，完全不参考 | 10–14h | 结果与上一行接近，只是少了现成的规约可参考 |

## 2. 时机与顺序

可以现在开始。建仓库本身是 M0 的任务；工程骨架不依赖未定的业务规则，可以与 M0 并行（开发计划 3.1 节已记录这项调整）。核心表、事务和调剂从 M2 开始，仍须等 `req-v2.0`。

1. **移走模板**：把 `comm-java/` 移到项目目录之外，例如 `~/archive/comm-java`。移走比加入 `.gitignore` 可靠：忽略规则可以被 `git add -f` 绕过，也挡不住 IDE 索引和全文搜索。
2. **第一次提交**：
   - 运行 `git init -b main`。
   - 先写好 `.gitignore`、`.gitattributes`、`.editorconfig`，再按路径逐个暂存，不用 `git add .`。
   - 第一次提交只包含未改动的 v1.2 需求文档、评审意见、开发计划、这份文档和上述工程文件。
   - 提交后打 tag `req-v1.2`。
3. **ADR 与账号角色**：
   - 写 5 份 ADR：版本基线、认证方案、时钟与时区、事务隔离级别，以及数据库迁移、集成测试数据库与单仓库。
   - 确认每个账号只有一个角色，与 Q-14 一起定。第一份迁移脚本就要建 `sys_user`，所以这件事要先定。
4. **生成工程**：生成 `backend/` 和 `frontend/`。第一个代码 PR 只包含生成结果和让构建通过的最少改动：手动加入的 MyBatis starter、包名、MySQL 连接配置、测试库保护与冒烟测试、本机建库脚本、CI workflow 及其挂载的 MySQL 配置文件，以及 README。
5. **其余 M1 任务**：每项一个 PR，依次是：
   1. 错误模型；
   2. 安全配置与 `sys_user`；
   3. `GET /api/batches`；
   4. 登录页与路由守卫；
   5. 权限测试；
   6. `deploy/`。

风险：搭骨架比写决策记录更有意思，容易挤占 M0。M0 保持 3 周的时间盒，骨架只做 M1 清单里的事，新想法记进 backlog。

## 3. 本机准备

| 项目 | 做法 |
| --- | --- |
| JDK 17 | `brew install --cask temurin@17`，安装到 `/Library/Java/JavaVirtualMachines/temurin-17.jdk`。当前环境中的 `JAVA_HOME` 指向不存在的 `/Library/Java/JavaVirtualMachines/jdk-17.jdk`，而且不是在 `~/.zshrc` 或 `~/.zprofile` 里设置的。要找到设置它的地方，改为 `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`，否则 `./mvnw` 会失败。装好后用 `java -version` 和 `./mvnw -v` 确认 |
| Maven | 不单独安装，本机和 CI 都使用生成的 Maven Wrapper（`./mvnw`） |
| MySQL 8.4 | `brew install mysql@8.4`，用 `brew services start mysql@8.4` 启动。它是 keg-only 包，需要把 `$(brew --prefix mysql@8.4)/bin` 加入 PATH。建一个开发库和一个测试库，测试库名以 `_test` 结尾 |
| Docker | 本机不装。CI 的 runner 和服务器上有 Docker |
| Node | 使用 24 LTS（ADR 0001）。现有的 24.19 满足 create-vue 和锁定依赖的要求（≥ 24.15），版本写在 `.nvmrc` 和 `package.json` 的 `engines` 中 |
| 包管理器 | npm，CI 里用 `npm ci` |
| IDE | IntelliJ IDEA，Project SDK 选 Temurin 17 |
| git 与 GitHub | 本机已配置 git 身份。推送前准备 SSH key 或凭据助手；`gh` 未安装，按需安装 |

## 4. 本机不装 Docker 时的测试与部署

- **集成测试连接外部 MySQL，不用 Testcontainers**。在 Initializr 里不要勾选 Testcontainers。
  - 本机：连接 Homebrew 安装的 MySQL 8.4，测试库名以 `_test` 结尾。
  - CI：checkout 之后，在 runner 上用 `docker run` 启动同一补丁版本的 `mysql:8.4` 镜像，挂载仓库里的配置文件；等数据库就绪后再运行 `./mvnw -B verify`。
  - 测试 profile 的连接地址和密码从环境变量读取，默认指向 `localhost:3306` 上的测试库。
- **每次测试从空库开始**：
  - 只在 test profile 允许 Flyway clean，测试启动时先 clean 再 migrate。
  - clean 之前校验库名以 `_test` 结尾，防止误清开发库。
  - 并发测试要提交真实数据，不能靠事务回滚恢复，数据由测试自己清理。
- **三处 MySQL 行为一致**：
  - 应用在每个连接上设置会话时区（UTC）、`sql_mode` 和 `innodb_lock_wait_timeout=5`，所以本机不必修改 MySQL 的服务器配置。
  - 服务器级的设置（字符集默认值、默认时区、`innodb_print_all_deadlocks=ON` 等）写在 `deploy/mysql/conf.d/` 下的 `.cnf` 里，生产的 Compose 和 CI 的 `docker run` 都挂载它。
  - CI 和 Compose 使用同一个镜像标签，补丁版本与本机相同。
- **时区固定**：本机在 UTC-8，GitHub runner 在 UTC，用户大概率在 UTC+8。测试 JVM、IDE 运行配置和 Dockerfile 都显式设置 `-Duser.timezone`，取值由时区 ADR 决定。否则同一个时间窗测试，可能在本机通过、在 CI 失败。
- **镜像在服务器上构建**：本机是 arm64，服务器多半是 x86。在服务器上从仓库构建镜像，以后也可以改由 CI 构建并推送到镜像仓库。
- **代价**：
  - 本机测试共用一个 MySQL 实例，不像容器那样每次都是全新环境，测试之间要自己清理数据。
  - 不建议改用服务器上的 Docker 跑测试：测试和线上环境会混在一起，还要把 Docker 守护进程暴露到网络上。

## 5. 生成参数

**后端（start.spring.io）**

- **项目选项**：Maven、Java 17、Spring Boot 4.2.x 的最新补丁版本；打包方式 Jar；配置格式 YAML。
- **坐标**：Group `com.topicmatching`，Artifact `topic-matching`，Package `com.topicmatching`。坐标可以按需修改，例如改成 `io.github.<GitHub 用户名>`，但不要沿用模板的 `com.zeroone.star`。
- **勾选的依赖**：Spring Web、Spring Security、Validation、Flyway Migration、MySQL Driver、Spring Boot Actuator、Lombok。生成的测试依赖保持原样。
- **手动加入 MyBatis**：加入 `org.mybatis.spring.boot:mybatis-spring-boot-starter:4.1.0`。Initializr 对 Boot 4.2 不提供 MyBatis 选项，而 4.1.0 是基于 Boot 4.1.0 构建的，所以第一个 Mapper 集成测试就是兼容性冒烟测试；不通过就回退到 Boot 4.1.x。
- **用到时再加**：
  - springdoc-openapi 3.2.x：M3。
  - Apache POI：M3 导入、M5 导出。
  - jqwik 和 JaCoCo：M2。
- **不加**：Spring Cloud、Nacos、Redis、MyBatis-Plus、Druid、Knife4j、Hutool、MapStruct、EasyExcel、JWT 库、H2。

**包结构**

顶层按功能分包，包内保留熟悉的 Controller / Service / Mapper 分层。

```text
com.topicmatching
├─ TopicMatchingApplication
├─ common/error    ErrorCode、BusinessException、GlobalExceptionHandler（ProblemDetail）
├─ common/config   Clock、Jackson 与时间设置
├─ auth            SecurityConfig、登录与退出处理、401/403 处理、DbUserDetailsService、CurrentUser、AuthController
├─ user            Role、SysUser、SysUserMapper
└─ batch           BatchController、BatchService、BatchMapper
```

- **后续扩展**：各里程碑按需新增 topic、application、admission、allocation 等包。allocation 下的算法子包不依赖 Spring 和 MyBatis。
- **规则**：
  - 跨功能只调用对方的 Service，不直接使用对方的 Mapper。
  - `@Transactional` 只放在 Service 的 public 方法上。
- **为什么按功能分包**：录取和调剂的规则各自集中在一个包里，M2 的覆盖率门槛也可以直接按包设置。

**前端**

- 运行 `npm create vue@latest frontend`（加 `--bare`，不生成示例代码），选择 TypeScript、Vue Router、Pinia、Vitest、ESLint（create-vue 会同时加入 Oxlint）、Prettier；不选 JSX 和端到端测试。
- 再安装 `element-plus`、`axios`。
- Element Plus 全量注册，使用 zh-cn 语言包。
- 在 `vite.config.ts` 中把 `/api` 代理到 `http://127.0.0.1:8080`，让开发环境和生产一样同源。
- TypeScript 保持 create-vue 生成的 6.0.x；提交 `package-lock.json`。

**根目录工程文件**

- `.gitignore`：
  - IDE 与系统文件：`.idea/`、`out/`、`.DS_Store`。
  - 前端产物：`node_modules/`、`dist/`。
  - 环境变量文件：`.env*`，但保留 `.env.example`。
  - 密钥文件：`*.pem`、`*.key`、`*.jks`、`*.p12`、`*.pfx`。
  - 防止误提交模板：`/comm-java/`。
- `.gitattributes`：统一 LF；`*.cmd` 用 CRLF；图片和 xlsx 标为二进制。
- `.editorconfig`：UTF-8、LF；Java、XML、SQL 缩进 4 格，TS、Vue、JSON、YAML 缩进 2 格。
- `.nvmrc`。
- `README.md`：新克隆的仓库按它一条命令就能启动。

## 6. 从模板借鉴的内容

只按思路重写，不复制代码。

| 模板中的来源 | 新项目中的位置 | 改法 | 时机 |
| --- | --- | --- | --- |
| `README.md` 的分层与命名规约、`imgs/layer.png` | `docs/design/architecture.md` | 保留“超过两个参数不用 Map 传递”、方法前缀、路径段用 kebab-case。路径按 SRS §9.2：资源名用复数，状态迁移用 `POST .../{id}/<动作>`，去掉 `/user/add-user` 这类动词前缀。分层图用 Mermaid 重画，去掉 JsonVO 一层 | M1 |
| `ResultStatus`，以及网关统一包装响应的做法 | `common/error`：ErrorCode、BusinessException、GlobalExceptionHandler | 返回 HTTP 状态码 + ProblemDetail（含 code、traceId、errors），不用“HTTP 200 + code”的包装。先只放 M1 用到的码（未登录、无权限、校验失败、不存在、内部错误），业务码随功能加入 | M1 |
| `UserHolder`、`UserDTO` | `auth/CurrentUser` | 当前用户放在会话的 SecurityContext 里，Controller 用 `@AuthenticationPrincipal` 获取；不从请求头读取身份 | M1 |
| `LoginController`、`LoginVO`、`LoadUserDetailServiceImpl` | `auth` 包 | 接口：`POST /api/auth/login` 用 Spring Security 表单登录，成功和失败都返回 JSON；`GET /api/auth/me` 返回当前用户；`POST /api/auth/logout` 使会话失效并返回 204。`DbUserDetailsService`：用 MyBatis 按用户名查 `sys_user`，密码用 BCrypt，禁用账号不能登录，用户名或密码错误时统一提示 | M1 |
| 网关的白名单与按角色鉴权 | `auth/SecurityConfig` | 一条 SecurityFilterChain：登录和健康检查公开；`/api/admin/**`、`/api/teacher/**`、`/api/student/**` 按角色限制；其余接口需要登录 | M1 |
| `comm-common` 的 `config/application.yaml` | `application.yaml`、`application-dev.yaml`、`application-prod.yaml` | 密钥和数据源从环境变量读取；actuator 只开放 health 和 info。时间相关的 GMT+8、`date-format` 不沿用，时区按 ADR。`non_null` 也不要顺手沿用，序列化策略单独决定。上传大小限制等到 M3 做导入时再加，与 Nginx 保持一致 | M1 |
| `README.md` 的数据源示例（只取思路） | 时区与字符集的 ADR | 记录连接时区、utf8mb4 与排序规则。注意 `utf8mb4_0900_ai_ci` 下用户名的唯一约束不区分大小写和重音。不复制任何值 | M1 |
| Dockerfile 用环境变量传 JVM 参数和 profile 的做法 | `backend/Dockerfile`、`deploy/docker-compose.yml` | 多阶段构建，运行时用 Temurin 17 JRE；非 root 用户；exec 形式的 ENTRYPOINT；健康检查；只有 Nginx 发布端口 | M1 部署演练 |
| `lombok.config` | `backend/lombok.config` | 唯一直接复用的文件：保留 `config.stopBubbling=true` 和 `lombok.equalsAndHashCode.callSuper=call`，加 `lombok.addLombokGeneratedAnnotation=true`。请求、响应和查询对象优先用 record | M1 |
| `.gitignore` | 根目录 `.gitignore` | 取其中通用的规则，补充第 5 节列出的条目 | 第一次提交 |
| `PageQuery`、`PageDTO` | `common/web`：PageQuery、PageResult（record） | page 默认 1，size 默认 20、最大 100；不依赖 MyBatis-Plus 的 Page | M3 |
| `SwaggerCore` | `common/config/OpenApiConfig` | springdoc 3.2.x；生产环境关闭文档界面；导出单一的 `docs/api/openapi.json` 供 CI 比对 | M3 |

## 7. 不带走的部分

- **构建配置**：所有 POM 和 `settings.xml`。POM 是 JDK 8 的微服务基线，默认 `skipTests=true`，还依赖私有插件；`settings.xml` 里有私有仓库凭据。
- **微服务部分**：`comm-gateway`、`comm-doc`、`comm-apis`、Nacos 的 bootstrap 配置、Feign 与 Sentinel 配置。
- **OAuth2 授权服务器与 JWT**：`comm-oauth2`、`jwt/*`、`public.pem`、各个 token DTO。
- **本期不需要的组件**：Redis、FastDFS、短信、邮件、PDF、EasyExcel、定时任务、菜单树、JsonVO 统一包装、启动 Banner。
- **原样的 Dockerfile**：基于 openjdk:8，以 root 用户运行，通过 TCP 2375 远程连接 Docker。
- **所有写死的 IP 和密码**。

## 8. M1 实现时要补上的细节

这些是评估中发现的问题：

- **`GET /api/batches` 需要一张表**：M1 用迁移建最小的 `selection_batch`（id、name、created_at），M2 用新迁移补字段。开发计划已同步修改。
- **生产环境的第一个管理员**：应用启动时如果没有管理员账号，就用环境变量提供的用户名和密码创建一个，密码在运行时哈希。演示用的教师和学生账号只放在开发数据里，不写进 V1 迁移。
- **CSRF**：
  - 后端用 `csrf(csrf -> csrf.spa())`。
  - 前端进入登录页前和退出后，各请求一次 `GET /api/auth/me`，以拿到 `XSRF-TOKEN` cookie；未登录时这个请求返回 401，但同样会下发 cookie。
  - axios 对同源请求会自动带上 `X-XSRF-TOKEN` 头。
  - 测试：不带这个头的登录请求应返回 403。
- **401 与错误分发**：
  - 未登录时返回 ProblemDetail 格式的 401，不重定向到登录页。
  - 放行 `DispatcherType.ERROR`，否则公开接口上的报错可能变成 401。
- **由 Nginx 终止 TLS**：
  - Nginx 设置 `X-Forwarded-Proto` 和 `X-Forwarded-For`，后端配置 `server.forward-headers-strategy=native`。
  - 会话 cookie 设为 Secure、HttpOnly、SameSite=Lax，并设置空闲超时。
  - Nginx 只代理 `/api`，不暴露 `/actuator`。
