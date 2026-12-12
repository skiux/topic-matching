# 0002 认证方案：服务端会话 + CSRF

- 状态：已接受
- 日期：2026-12-12
- 类型：技术
- 关联：ENG-10；评审意见 3.6 节（传输与认证安全）；Q-14；AC-22、AC-44

## 背景

系统只部署一个后端实例，前后端经 Nginx 同源访问。用户是本校学生、教师和管理员，约一千人，不对接统一身份认证（Q-14）。

## 考虑过的方案

- JWT 无状态令牌：要处理令牌刷新、吊销和存储位置，单实例部署得不到好处。
- 自建 OAuth2 授权服务器：对单个应用过重。

## 决策

1. **会话认证**：使用 Spring Security 的服务端会话认证。会话保存在应用内存中，应用重启后用户需要重新登录。将来如果要多实例部署，再改为 Spring Session JDBC。
2. **登录接口**：
   - `POST /api/auth/login`：走 Spring Security 表单登录，表单字段为 username、password；成功和失败都返回 JSON。
   - `GET /api/auth/me`：返回当前用户。
   - `POST /api/auth/logout`：使会话失效，返回 204。
   - 未登录访问受保护接口时返回 401 ProblemDetail，不重定向；越权访问返回 403。
3. **CSRF**：保护保持开启，令牌通过 cookie 传递，配置为 `csrf(csrf -> csrf.spa())`。前端在进入登录页前和退出后各请求一次 `GET /api/auth/me`，以获得 `XSRF-TOKEN` cookie；axios 对同源请求会自动回传 `X-XSRF-TOKEN` 头。
4. **角色**：每个账号只有一个角色，取值为 STUDENT、TEACHER、ADMIN。用户名为学号或工号。接口按角色分区：`/api/admin/**`、`/api/teacher/**`、`/api/student/**`。
5. **密码**：使用 `DelegatingPasswordEncoder`（默认 bcrypt）。用户名或密码错误时统一提示，不区分“用户不存在”和“密码错误”。
6. **首个管理员**：生产环境启动时，如果还没有任何管理员，就用环境变量提供的用户名和密码创建一个，密码在运行时哈希。开发环境的演示账号只放在开发数据中，不写进迁移脚本。
7. **TLS 与 cookie**：
   - Nginx 终止 TLS，并转发 `X-Forwarded-Proto`、`X-Forwarded-For`；后端设置 `server.forward-headers-strategy=native`。
   - 会话 cookie 设为 HttpOnly、SameSite=Lax，生产环境加 Secure；空闲超时 30 分钟。

## 后果

- 实现简单，退出登录和禁用账号立即生效，不需要处理令牌刷新和吊销。
- 应用重启会让所有在线用户掉线，部署要安排在非填报时段。
- 只能单实例部署；横向扩展需要改用共享会话存储。
- 登录失败次数限制（按“账号 + IP”）和志愿提交限流在 M6 的安全检查中实现。
