# 架构设计

> 状态：与 v1.0.0-rc.2 的代码一致（2026-12-23）。由需求文档 v1.2 §8.2 迁出，按 ADR 0001–0005 和 `docs/project-setup.md` 更新。
> 依据：需求规格 §8；ADR 0001–0005；决策记录 0006–0019。

## 1. 总体结构

- B/S 架构，前后端分离，同源部署：浏览器只访问 Nginx，Nginx 提供前端静态文件，并把 `/api` 转发给后端。
- 单体应用，不引入微服务、消息队列或额外的缓存组件（决策 0019 第 11 条）。
- 生产环境为一台服务器，用 Docker Compose 运行 Nginx、后端和 MySQL；MySQL 端口不对外发布。

```mermaid
flowchart LR
    B[浏览器] --> N[Nginx：TLS、静态文件、/api 转发]
    N --> S[Spring Boot：Spring Security 过滤器]
    S --> F[各功能模块：Controller / Service / Mapper]
    F --> A[统一录取服务 AdmissionService]
    F --> M[(MySQL 8.4)]
    A --> M
```

## 2. 后端分包

顶层按功能分包，包内按 Controller / Service / Mapper 分层（`docs/project-setup.md` 第 5 节）。

| 包 | 职责 | 引入时间 |
| --- | --- | --- |
| `common/error` | 错误码 enum、业务异常、全局异常处理（ProblemDetail） | M1 |
| `common/web` | 请求追踪号（traceId）、分页的请求与响应对象 | M1 |
| `common/table` | 读取上传的 .xlsx 或 CSV 表格，收集逐行的错误；不涉及具体业务 | M3 |
| `common/text` | 按数据库排序规则比较文字（忽略大小写、重音和全角半角） | M6 |
| `common/config` | Clock、Jackson 与时间设置、接口文档（springdoc） | M1 |
| `common/transaction` | 写事务的注解 `@WriteTransaction`：事务与死锁、锁等待超时后的整体重试 | M2 |
| `auth` | 安全配置、登录与退出、登录失败锁定、当前用户、401/403 处理、结束某个账号的全部会话 | M1 |
| `user` | 账号与角色、随机密码的生成 | M1 |
| `batch` | 批次、轮次、阶段与推进 | M1 起 |
| `person` | 学生、教师、专业、导入与参与名单 | M3 |
| `topic` | 题目、审核、面向专业 | M3 |
| `quota` | 教师名额、专业配额、选报限额 | M2–M3 |
| `application` | 志愿填报、撤回、排序及其限流，分段处理 | M2 |
| `admission` | 统一录取服务、确认、拒绝、解除 | M2 |
| `allocation` | 调剂冻结、提交、作废；其中 `algorithm` 子包不依赖 Spring 和 MyBatis | M2–M5 |
| `publication` | 公示与导出 | M4–M5 |
| `oplog` | 业务流水 | M2 起 |
| `reconciliation` | 核对计数器和状态与明细是否一致；只读，直接查询各表 | M2 |

规则：

- 跨功能只调用对方的 Service，不直接使用对方的 Mapper。
- `@Transactional` 只放在 Service 的 public 方法上，不在同一个类内部调用事务方法（ADR 0004、`docs/design/concurrency.md`）。
- 所有录取（教师录取、调剂提交、人工指派、预分配）都经过 AdmissionService，名额与占位的校验只实现一处（明确需求；决策 0010 第 4 条、0012 第 2 条）。
- 有第二种实现之前，Service 使用具体类，不先抽接口。

重置密码或停用账号后结束该账号的会话：

- `SessionRegistry` 在内存中登记全部会话（单实例，NFR-06），不限制同一用户的会话数。事务提交后，`SessionService.endAll` 把该账号的会话标记为过期，每个会话的下一次请求返回 401。
- 登录在校验密码之后才登记会话，其间提交的重置或停用找不到这个会话。因此登录成功后再读一次账号，`updated_at` 有变化时按登录失败处理。

登录失败锁定与提交限流（决策 0019 第 10、16 条）：

- 计数都在内存中（单实例，NFR-06），时间取自注入的 Clock。
- 锁定在 `LockingAuthenticationProvider` 中判断：校验密码之前先把这次尝试计为失败，成功后清零，所以同时到达的请求也不能多试；计数使用查询账号的同一个用户名，与请求地址的写法无关。
- 数据库的排序规则比计数忽略更多的差异，例如零宽字符。账号因此只接受与计数口径一致的写法，其余按用户名不存在处理（#198）。
- 提交限流由 Spring MVC 的拦截器在读取请求体之前判断，按用户 ID 记录最近 30 次请求的时间。

导入人员：

- 读取文件 → 整份校验 → 为新账号生成密码并计算 BCrypt 哈希 → 在一个事务内重新校验并写入。每个哈希约 0.1 秒，所以放在事务之外，用全部处理器并行计算；1000 个新账号在 2 核上约 40 秒，10 核上约 11 秒（2026-12-22 测得）。
- 上传限制为 2 MB、5000 行。Nginx 对导入接口单独放宽到 10 MB 和 10 分钟，超过 2 MB 的文件由后端返回错误体，超过 10 MB 的由 Nginx 直接拒绝（413）。
- 密码只在响应中出现一次。响应丢失时，已建立的账号须重置密码。

## 3. 前端

- Vue 3.5 + TypeScript 6.0 + Vite + Pinia + Vue Router + Element Plus（ADR 0001）。
- 路由按角色分区（`/admin`、`/teacher`、`/student`），路由守卫用 `GET /api/auth/me` 判断登录状态和角色。
- axios 统一封装：同源请求自动携带 CSRF 令牌；ProblemDetail 的 detail 说明了具体原因时显示 detail，否则按 code 显示提示文字；errors[] 中的原因显示在字段旁或附在提示文字之后；401 跳转登录页，409 刷新数据。
- 时间按业务时区 Asia/Shanghai 显示和输入（ADR 0003）。输入用浏览器的 `datetime-local` 控件（`TimeInput.vue`）：它只处理不带时区的文字，由 `utils/time.ts` 换算；Element Plus 的日期选择器在内部按浏览器时区保存时间，“此刻”按钮和夏令时开始时跳过的时间会出错。
- 外观统一：配色、字体和 Element Plus 组件的通用样式在 `styles/theme.css`；页面由公用组件组成，`PageSection` 为一张卡片，`StatList` 显示数量，`StatusTag` 显示状态，状态的中文名称和颜色在 `utils/status.ts`。

## 4. 部署

- Nginx 终止 TLS，设置 `X-Forwarded-Proto`、`X-Forwarded-For`；只转发 `/api`，不暴露 `/actuator`（ADR 0002）。页面的安全响应头也由它设置，包括只允许本站脚本和请求的内容安全策略。
- 前端构建产物和 `deploy/nginx.conf` 打包在 Nginx 镜像里（`frontend/Dockerfile`）；证书放在服务器的 `deploy/certs/`，只读挂载。
- 后端镜像基于 Temurin 17 JRE，以非 root 用户运行；JVM 参数含 `-Duser.timezone=UTC -Dfile.encoding=UTF-8`（ADR 0003）。
- MySQL 8.4 挂载 `deploy/mysql/conf.d/`（ADR 0005）。
- 每日 `mysqldump --single-transaction` 备份；升级顺序固定为“备份 → 迁移 → 启动”。部署与恢复步骤写在 `docs/ops/deployment.md`，并在 M1 的部署演练中实际恢复一次（决策 0019 第 15 条）。

## 5. 命名与接口约定

- 领域对象：表对应的实体类不加后缀；请求、查询、响应对象分别用 `XxxRequest`、`XxxQuery`、`XxxResponse`，优先用 record。
- 超过两个参数的查询封装为 Query 对象，不用 Map 传递。
- 方法前缀：Service 用 get / list / count / save / update / remove；Mapper 用 select / count / insert / update / delete。
- 接口路径：统一前缀 `/api/{admin|teacher|student}`；资源名用复数；多个单词用 kebab-case；状态迁移用 `POST .../{id}/<动作>`，例如 `/applications/{id}/admit`。不用 `/user/add-user` 这类动词路径。
