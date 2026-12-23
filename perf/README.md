# 压测

`submit-applications.js` 是冒烟压测：300 名学生登录后同时加载题目列表，各提交 3 条志愿，集中在 20 道热门题，之后每 20 秒刷新一次列表，共两次。目的是确认响应时间的量级和不超额，不代替决策 0016 规定的正式压测（M6）。

需要 k6、本机的 MySQL 和 Python 3，在仓库根目录执行：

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

3. 导入演示数据，记下输出的 batch_id、round_id、first_topic_id。默认为 1000 名学生、100 名教师、300 道题；调整数量的方法见文件开头：

   ```bash
   mysql -uroot topic_matching_perf < db/demo/demo-data.sql
   ```

4. 运行压测，然后执行核对：

   ```bash
   k6 run -e BATCH_ID=<batch_id> -e ROUND_ID=<round_id> -e FIRST_TOPIC_ID=<first_topic_id> perf/submit-applications.js
   python3 perf/check_invariants.py topic_matching_perf <batch_id>
   ```

`submit_accepted` 应等于有效志愿数，即 20 道题 × 选报上限 6 = 120；`submit_refused` 是规则要求的拒绝；`failed` 必须为 0。`submit_time`、`list_time` 分别是提交和加载列表的响应时间。
