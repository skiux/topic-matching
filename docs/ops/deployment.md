# 部署与运维

> 依据：NFR-06；决策 0019 第 15 条；ADR 0001、0002、0005；`docs/design/architecture.md` 第 4 节
> 适用范围：单台服务器，用 Docker Compose 运行 Nginx、后端和 MySQL。

命令都以 root 执行（先运行 `sudo -i`），代码放在 `/opt/topic-matching`。

## 1. 服务器

- Ubuntu 24.04 LTS，4 核 8 GB，磁盘可用空间不少于 20 GB。
- 镜像在服务器上构建，需要能访问 Docker Hub、Maven Central 和 npm registry。
- 防火墙只需开放 22、80、443。后端和 MySQL 不发布端口。
- 时间窗以服务器时间为准：`timedatectl` 应显示 `System clock synchronized: yes`。

## 2. 首次部署

1. 安装 Docker（取自 [Docker 官方文档](https://docs.docker.com/engine/install/ubuntu/)）：

   ```bash
   apt update && apt install -y ca-certificates curl git
   install -m 0755 -d /etc/apt/keyrings
   curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
   chmod a+r /etc/apt/keyrings/docker.asc
   tee /etc/apt/sources.list.d/docker.sources <<EOF_SOURCES
   Types: deb
   URIs: https://download.docker.com/linux/ubuntu
   Suites: $(. /etc/os-release && echo "$VERSION_CODENAME")
   Components: stable
   Architectures: $(dpkg --print-architecture)
   Signed-By: /etc/apt/keyrings/docker.asc
   EOF_SOURCES
   apt update
   apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
   ```

2. 取得代码，切换到要部署的版本：

   ```bash
   git clone https://github.com/skiux/topic-matching.git /opt/topic-matching
   cd /opt/topic-matching && git checkout <版本 tag>
   cd deploy
   ```

3. 填写密码。`.env` 只允许 root 读取；密码只用字母和数字，原因见文件开头的说明：

   ```bash
   install -m 600 .env.example .env
   openssl rand -hex 24        # 每个密码各生成一次
   nano .env
   ```

4. 准备证书。没有正式证书时生成自签证书，浏览器会提示不受信任；有正式证书时，放到 `certs/server.pem`（含中间证书）和 `certs/server.key`：

   ```bash
   ./create-certificate.sh <域名或 IP>
   ```

5. 构建并启动。命令在三个服务都健康后返回；后端启动时自动建表：

   ```bash
   docker compose up -d --build --wait
   ```

6. 从外部检查。密码取自 `.env` 中的 `INITIAL_ADMIN_PASSWORD`：

   ```bash
   ./smoke-test.sh https://<域名或 IP> admin
   ```

7. 用浏览器打开 `https://<域名或 IP>` 登录，然后删除 `.env` 中 `INITIAL_ADMIN_USERNAME`、`INITIAL_ADMIN_PASSWORD` 的值，它们只在没有管理员账号时使用。

8. 按第 3 节设置每日备份。

M3 之前没有创建批次的接口，需要批次时用 SQL 插入一条。容器里没有设置 locale，不写 `--default-character-set=utf8mb4` 时中文会变成乱码：

```bash
docker compose exec -T mysql sh -c \
  'MYSQL_PWD=$MYSQL_ROOT_PASSWORD exec mysql --user=root --default-character-set=utf8mb4 topic_matching' <<< \
  "INSERT INTO selection_batch (name, status, created_at) VALUES ('演练批次', 'DRAFT', UTC_TIMESTAMP(3))"
```

## 3. 每日备份

`backup.sh` 用 `mysqldump --single-transaction` 导出整个数据库，不影响正在使用的用户；文件在 `deploy/backups/`，默认保留 14 天。每天 3:00 执行：

```bash
echo '0 3 * * * root /opt/topic-matching/deploy/backup.sh >> /var/log/topic-matching-backup.log 2>&1' \
  > /etc/cron.d/topic-matching
```

- 备份与数据库在同一块磁盘上，磁盘损坏时会一起丢失，须定期复制到另一台机器。
- 备份含有师生的个人信息，不能放进 Git 仓库或公开的存储。
- 每周看一次日志和文件大小，确认备份仍在生成。

## 4. 恢复

```bash
./restore.sh backups/<文件名>.sql.gz
```

脚本先检查文件是否完整并要求输入 `yes`，然后停止后端、重建数据库、导入备份，最后启动后端。备份之后写入的数据会丢失。

- 如果备份来自较旧的版本，后端启动时会自动执行之后的迁移。
- 恢复到新服务器：先完成第 2 节的第 1–5 步，把备份文件复制过去，再运行 `restore.sh`。
- 恢复后运行 `smoke-test.sh`，并用管理员账号登录核对批次。

## 5. 升级

顺序固定为“备份 → 迁移 → 启动”。会话保存在后端内存中，升级后在线用户须重新登录，因此安排在非填报时段。

```bash
cd /opt/topic-matching/deploy
./backup.sh
git fetch --tags && git checkout <新版本 tag>
docker compose up -d --build --wait     # 后端启动时先执行迁移，再提供服务
./smoke-test.sh https://<域名或 IP> <管理员用户名>
```

迁移只能向前。升级失败需要回退时，用升级前的备份恢复：

```bash
git checkout <旧版本 tag>
docker compose build
./restore.sh backups/<升级前的备份>.sql.gz
docker compose up -d --wait
```

## 6. 日常操作

| 目的 | 命令 |
| --- | --- |
| 查看状态 | `docker compose ps` |
| 查看后端日志 | `docker compose logs --tail 200 -f backend` |
| 按页面上的追踪号查日志 | `docker compose logs backend \| grep <traceId>` |
| 停止、启动 | `docker compose stop`、`docker compose start` |
| 更换证书 | 替换 `certs/` 中的两个文件，然后 `docker compose restart nginx` |
| 清理旧镜像 | `docker image prune` |

- 不要在服务器上运行 `docker compose down --volumes`，它会删除数据库。
- 修改 `.env` 中的数据库密码不会改变 MySQL 中的账号。要先在 MySQL 中执行 `ALTER USER 'topic_matching'@'%' IDENTIFIED BY '<新密码>'`，再改 `.env` 并运行 `docker compose up -d`。
- `docker compose up` 一直不返回时，另开终端用 `docker compose ps` 和 `docker compose logs` 查看哪个服务没有变为 healthy。

## 7. 演练记录

CI 的 Deployment job 在每个 PR 上执行一次完整演练：构建并启动 → 插入一个批次 → 备份 → 删除全部容器和数据卷 → 重新启动 → 恢复 → 再次备份，两份备份须逐字节相同 → 再次运行 smoke test。

| 日期 | 环境 | 结果 | 用时 |
| --- | --- | --- | --- |
| 2026-12-22 | GitHub Actions，ubuntu-24.04，全新的数据卷 | 恢复后与备份逐字节一致，smoke test 通过 | 恢复 8 秒（空库加一个批次） |
| — | 真实服务器 | 尚未执行 | — |
