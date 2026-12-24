# 压测

| 脚本 | 内容 |
| --- | --- |
| `submit-applications.js` | 决策 0016 的场景：第一轮填报开放，300 名学生在 10 秒内开始，每人加载一次题目列表，提交 1–3 条志愿，约 80% 集中在 20 道热门题，之后每 20 秒刷新一次列表，共 5 分钟 |
| `login.js` | 300 名学生在 10 秒内登录，只记录耗时 |
| `whole_batch.py` | 1000 名学生、100 名教师走完两轮双选和调剂，全部学生每 20 秒加载一次页面；记录管理员每一步的耗时和同一时刻页面的响应时间 |
| `check_invariants.py` | 压测后执行核对 SQL，并列出有效志愿数 |

结果见 [docs/test/performance-report.md](../docs/test/performance-report.md)。

## 本机

需要 k6、本机的 MySQL 和 Python 3，在仓库根目录执行。结果只说明量级，不能代替规定环境中的压测。

1. 建立专用的数据库，每次压测前重建：

   ```bash
   mysql -uroot -e "DROP DATABASE IF EXISTS topic_matching_perf; CREATE DATABASE topic_matching_perf;
     GRANT ALL PRIVILEGES ON topic_matching_perf.* TO 'topic_matching'@'localhost', 'topic_matching'@'127.0.0.1'"
   ```

2. 启动后端，它会建好各张表：

   ```bash
   (cd backend && ./mvnw -DskipTests package)
   SPRING_PROFILES_ACTIVE=dev DB_NAME=topic_matching_perf java -jar backend/target/topic-matching-*.jar
   ```

3. 导入演示数据，记下输出的 batch_id、round_id、first_topic_id：

   ```bash
   mysql -uroot topic_matching_perf < db/demo/demo-data.sql
   ```

4. 运行压测，然后执行核对：

   ```bash
   k6 run -e BATCH_ID=<batch_id> -e ROUND_ID=<round_id> -e FIRST_TOPIC_ID=<first_topic_id> perf/submit-applications.js
   python3 perf/check_invariants.py topic_matching_perf <batch_id>
   k6 run perf/login.js
   ```

`failed` 必须为 0；`submit_accepted` 应等于核对时列出的有效志愿数；`submit_refused` 是规则要求的拒绝（选报人数已满）；`submit_time` 的 P95 应不超过 2 秒。

`whole_batch.py` 需要重新建库和导入数据，然后运行 `python3 perf/whole_batch.py <batch_id>`。

## 规定的环境（AC-25）

被测服务器为 4 核 8 GB，按 [部署文档](../docs/ops/deployment.md) 部署；k6 在同一局域网的另一台机器上运行。**演示账号的密码是公开的，只能在正式使用之前压测，结束后必须清除数据。**

1. 在服务器上完成部署后，导入演示数据：

   ```bash
   cd /opt/topic-matching/deploy
   docker compose exec -T mysql sh -c \
     'MYSQL_PWD=$MYSQL_ROOT_PASSWORD exec mysql --user=root topic_matching' < ../db/demo/demo-data.sql
   ```

2. 在另一台机器上运行，自签证书也可以：

   ```bash
   k6 run -e BASE_URL=https://<服务器> -e BATCH_ID=<batch_id> -e ROUND_ID=<round_id> \
     -e FIRST_TOPIC_ID=<first_topic_id> perf/submit-applications.js
   k6 run -e BASE_URL=https://<服务器> perf/login.js
   ```

3. 在服务器上核对：

   ```bash
   python3 ../perf/check_invariants.py topic_matching <batch_id> docker compose exec -T mysql sh -c \
     'MYSQL_PWD=$MYSQL_ROOT_PASSWORD exec mysql --user=root "$@"' mysql
   ```

4. 清除数据。这会删除数据库的全部内容：

   ```bash
   docker compose down --volumes && docker compose up -d --wait
   ```
