-- Demo data in the size of decision 0016: 1000 students of 4 majors, 100 teachers with 10 places each and
-- 300 topics with 1000 places. The first round is open for applications. All people are invented.
-- Load it into a migrated database that is not used for anything else:
--   mysql -uroot topic_matching_perf < db/demo/demo-data.sql
-- Accounts: 20230001 to 20231000 and T001 to T100, password "demo-password".

SET NAMES utf8mb4;
SET @password = '{bcrypt}$2y$10$e4GWPfSo.YKTAZgm3NmRbOk305IBe7/WMyyCdVV0GwD4iBm3J4wke';
SET @now = UTC_TIMESTAMP(3);

INSERT INTO major (name) VALUES ('计算机科学与技术'), ('软件工程'), ('网络工程'), ('信息安全');
SELECT MIN(id) INTO @major FROM major WHERE name IN ('计算机科学与技术', '软件工程', '网络工程', '信息安全');

CREATE TEMPORARY TABLE numbers (n INT PRIMARY KEY)
WITH RECURSIVE counter AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM counter WHERE n < 1000) SELECT n FROM counter;

INSERT INTO sys_user (username, password_hash, role, enabled, created_at, updated_at)
SELECT CONCAT(20230000 + n), @password, 'STUDENT', 1, @now, @now FROM numbers;
INSERT INTO sys_user (username, password_hash, role, enabled, created_at, updated_at)
SELECT CONCAT('T', LPAD(n, 3, '0')), @password, 'TEACHER', 1, @now, @now FROM numbers WHERE n <= 100;

-- 400, 300, 200 and 100 students
INSERT INTO student (user_id, student_no, name, major_id, class_name)
SELECT u.id, u.username, CONCAT('学生', LPAD(n, 4, '0')),
       @major + CASE WHEN n <= 400 THEN 0 WHEN n <= 700 THEN 1 WHEN n <= 900 THEN 2 ELSE 3 END, '2023 级'
FROM numbers JOIN sys_user u ON u.username = CONCAT(20230000 + n);
INSERT INTO teacher (user_id, teacher_no, name)
SELECT u.id, u.username, CONCAT('教师', LPAD(n, 3, '0'))
FROM numbers JOIN sys_user u ON u.username = CONCAT('T', LPAD(n, 3, '0'))
WHERE n <= 100;

INSERT INTO selection_batch (name, status, created_at) VALUES ('演示批次', 'IN_PROGRESS', @now);
SET @batch = LAST_INSERT_ID();
INSERT INTO selection_round
    (batch_id, round_no, round_type, status, stage, preference_limit, default_application_limit)
VALUES (@batch, 1, 'DUAL_SELECTION', 'IN_PROGRESS', 'FILLING', 3, 6),
       (@batch, 2, 'DUAL_SELECTION', 'NOT_STARTED', NULL, 3, 6),
       (@batch, 3, 'ALLOCATION', 'NOT_STARTED', NULL, 3, NULL);
INSERT INTO batch_student (batch_id, student_id, major_id, joined_at)
SELECT @batch, id, major_id, @now FROM student WHERE student_no BETWEEN '20230001' AND '20231000';
INSERT INTO batch_major_count (batch_id, major_id, participant_count, frozen_at)
SELECT @batch, major_id, COUNT(*), @now FROM batch_student WHERE batch_id = @batch GROUP BY major_id;

INSERT INTO teacher_quota (batch_id, teacher_id, capacity)
SELECT @batch, id, 10 FROM teacher WHERE teacher_no BETWEEN 'T001' AND 'T100';
INSERT INTO topic (batch_id, teacher_id, title, capacity, review_status)
SELECT @batch, q.teacher_id, CONCAT('演示题目 ', t.teacher_no, '-', n), IF(n = 3, 4, 3), 'APPROVED'
FROM teacher_quota q JOIN teacher t ON t.id = q.teacher_id JOIN numbers ON n <= 3
WHERE q.batch_id = @batch
ORDER BY n, q.teacher_id;
INSERT INTO topic_eligible_major (topic_id, major_id)
SELECT t.id, c.major_id FROM topic t JOIN batch_major_count c ON c.batch_id = t.batch_id WHERE t.batch_id = @batch;
-- BR-08: the quota of a major is n * capacity / N, rounded up
INSERT INTO topic_major_quota (topic_id, major_id, calculated_quota)
SELECT t.id, c.major_id, (c.participant_count * t.capacity + 1000 - 1) DIV 1000
FROM topic t JOIN batch_major_count c ON c.batch_id = t.batch_id WHERE t.batch_id = @batch;
INSERT INTO round_topic_limit (round_id, topic_id, application_limit)
SELECT r.id, t.id, r.default_application_limit
FROM topic t JOIN selection_round r ON r.batch_id = t.batch_id
WHERE t.batch_id = @batch AND r.default_application_limit IS NOT NULL;

DROP TEMPORARY TABLE numbers;
SELECT @batch AS batch_id, (SELECT id FROM selection_round WHERE batch_id = @batch AND round_no = 1) AS round_id,
       (SELECT MIN(id) FROM topic WHERE batch_id = @batch) AS first_topic_id;
