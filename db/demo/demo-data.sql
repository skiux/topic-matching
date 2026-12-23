-- Demo data: one batch whose first round is open for applications. All people are invented.
-- Load it into a migrated database that is not used for anything else. The numbers can be changed:
--   mysql -uroot topic_matching_perf < db/demo/demo-data.sql
--   mysql -uroot --init-command="SET @students = 60, @teachers = 12" topic_matching_dev < db/demo/demo-data.sql
-- The default is the size of decision 0016: 1000 students, 100 teachers with 10 places each, 300 topics.
-- Accounts: 20230001 and following, T001 and following, password "demo-password".

SET NAMES utf8mb4;
SET @students = COALESCE(@students, 1000), @teachers = COALESCE(@teachers, 100), @topics = COALESCE(@topics, 3);
SET @quota = GREATEST(CEIL(@students / @teachers), @topics);
SET @password = '{bcrypt}$2y$10$e4GWPfSo.YKTAZgm3NmRbOk305IBe7/WMyyCdVV0GwD4iBm3J4wke';
SET @now = UTC_TIMESTAMP(3);

CREATE TEMPORARY TABLE numbers (n INT PRIMARY KEY)
WITH RECURSIVE counter AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM counter WHERE n < 1000) SELECT n FROM counter;

INSERT INTO major (name) VALUES ('计算机科学与技术'), ('软件工程'), ('网络工程'), ('信息安全');
SELECT MIN(id) INTO @major FROM major WHERE name IN ('计算机科学与技术', '软件工程', '网络工程', '信息安全');

INSERT INTO sys_user (username, password_hash, role, enabled, created_at, updated_at)
SELECT CONCAT(20230000 + n), @password, 'STUDENT', 1, @now, @now FROM numbers WHERE n <= @students;
INSERT INTO sys_user (username, password_hash, role, enabled, created_at, updated_at)
SELECT CONCAT('T', LPAD(n, 3, '0')), @password, 'TEACHER', 1, @now, @now FROM numbers WHERE n <= @teachers;

-- 45 %, 30 %, 20 % and, as a small major, 5 % of the students
INSERT INTO student (user_id, student_no, name, major_id, class_name)
SELECT u.id, u.username, CONCAT('学生', LPAD(n, 4, '0')),
       @major + CASE WHEN n <= 0.45 * @students THEN 0 WHEN n <= 0.75 * @students THEN 1
                     WHEN n <= 0.95 * @students THEN 2 ELSE 3 END, '2023 级'
FROM numbers JOIN sys_user u ON u.username = CONCAT(20230000 + n)
WHERE n <= @students;
INSERT INTO teacher (user_id, teacher_no, name, title, research_area)
SELECT u.id, u.username, CONCAT('教师', LPAD(n, 3, '0')), ELT(1 + n % 3, '教授', '副教授', '讲师'),
       ELT(1 + n % 4, '数据挖掘', '计算机网络', '信息安全', '软件工程')
FROM numbers JOIN sys_user u ON u.username = CONCAT('T', LPAD(n, 3, '0'))
WHERE n <= @teachers;

INSERT INTO selection_batch (name, status, created_at) VALUES ('演示批次', 'IN_PROGRESS', @now);
SET @batch = LAST_INSERT_ID();
INSERT INTO selection_round
    (batch_id, round_no, round_type, status, stage, preference_limit, default_application_limit)
VALUES (@batch, 1, 'DUAL_SELECTION', 'IN_PROGRESS', 'FILLING', 3, 6),
       (@batch, 2, 'DUAL_SELECTION', 'NOT_STARTED', NULL, 3, 6),
       (@batch, 3, 'ALLOCATION', 'NOT_STARTED', NULL, 3, NULL);

-- The time windows of the template (rule-parameters.md, section 3); the topic review has just ended
INSERT INTO batch_stage (batch_id, stage_type, start_at, end_at)
VALUES (@batch, 'TOPIC_REVIEW', @now - INTERVAL 7 DAY, @now);
INSERT INTO round_stage (round_id, stage_type, start_at, end_at)
SELECT r.id, w.stage, @now + INTERVAL w.first_day DAY, @now + INTERVAL w.last_day DAY
FROM selection_round r
JOIN (SELECT 1 AS round_no, 'FILLING' AS stage, 0 AS first_day, 3 AS last_day
      UNION ALL SELECT 1, 'PROCESSING_1', 3, 5 UNION ALL SELECT 1, 'PROCESSING_2', 5, 7
      UNION ALL SELECT 1, 'PROCESSING_3', 7, 9 UNION ALL SELECT 1, 'CONFIRMING', 9, 11
      UNION ALL SELECT 2, 'FILLING', 11, 14
      UNION ALL SELECT 2, 'PROCESSING_1', 14, 16 UNION ALL SELECT 2, 'PROCESSING_2', 16, 18
      UNION ALL SELECT 2, 'PROCESSING_3', 18, 20 UNION ALL SELECT 2, 'CONFIRMING', 20, 22
      UNION ALL SELECT 3, 'PREF_FILLING', 22, 24) w ON w.round_no = r.round_no
WHERE r.batch_id = @batch;

INSERT INTO batch_student (batch_id, student_id, major_id, joined_at)
SELECT @batch, s.id, s.major_id, @now
FROM numbers JOIN student s ON s.student_no = CONCAT(20230000 + n) WHERE n <= @students;
INSERT INTO batch_major_count (batch_id, major_id, participant_count, frozen_at)
SELECT @batch, major_id, COUNT(*), @now FROM batch_student WHERE batch_id = @batch GROUP BY major_id;

-- The places of a teacher are spread over the topics, for example 3, 3, 4 or 1, 2, 2
INSERT INTO teacher_quota (batch_id, teacher_id, capacity)
SELECT @batch, t.id, @quota
FROM numbers JOIN teacher t ON t.teacher_no = CONCAT('T', LPAD(n, 3, '0')) WHERE n <= @teachers;
INSERT INTO topic (batch_id, teacher_id, title, requirements, topic_type, topic_source, content, capacity,
                   review_status)
SELECT @batch, q.teacher_id, CONCAT('演示题目 ', t.teacher_no, '-', n), '熟悉一门编程语言',
       ELT(1 + n % 2, '应用开发', '理论研究'), ELT(1 + n % 2, '教师自拟', '科研项目'),
       CONCAT('围绕', t.research_area, '完成一项设计或研究'),
       FLOOR(@quota * n / @topics) - FLOOR(@quota * (n - 1) / @topics), 'APPROVED'
FROM teacher_quota q JOIN teacher t ON t.id = q.teacher_id JOIN numbers ON n <= @topics
WHERE q.batch_id = @batch
ORDER BY n, q.teacher_id;

-- Every fifth topic is open to the two large majors only
INSERT INTO topic_eligible_major (topic_id, major_id)
SELECT t.id, c.major_id
FROM topic t JOIN batch_major_count c ON c.batch_id = t.batch_id
WHERE t.batch_id = @batch AND (t.id % 5 != 0 OR c.major_id < @major + 2);
-- BR-08: the quota of a major is n * capacity / N, rounded up; N counts the eligible majors only
INSERT INTO topic_major_quota (topic_id, major_id, calculated_quota)
SELECT t.id, c.major_id, (c.participant_count * t.capacity + s.participants - 1) DIV s.participants
FROM topic t
JOIN topic_eligible_major e ON e.topic_id = t.id
JOIN batch_major_count c ON c.batch_id = t.batch_id AND c.major_id = e.major_id
JOIN (SELECT e2.topic_id, SUM(c2.participant_count) AS participants
      FROM topic_eligible_major e2 JOIN batch_major_count c2 ON c2.batch_id = @batch AND c2.major_id = e2.major_id
      GROUP BY e2.topic_id) s ON s.topic_id = t.id
WHERE t.batch_id = @batch;
INSERT INTO round_topic_limit (round_id, topic_id, application_limit)
SELECT r.id, t.id, r.default_application_limit
FROM topic t JOIN selection_round r ON r.batch_id = t.batch_id
WHERE t.batch_id = @batch AND r.default_application_limit IS NOT NULL;


DROP TEMPORARY TABLE numbers;
SELECT @batch AS batch_id, (SELECT id FROM selection_round WHERE batch_id = @batch AND round_no = 1) AS round_id,
       (SELECT MIN(id) FROM topic WHERE batch_id = @batch) AS first_topic_id;
