-- Local development only: creates the dev and test databases and the application account.
-- The password below is a local default for a server bound to 127.0.0.1; production uses environment variables.
-- Run as the MySQL root user: mysql -uroot < db/local/create-databases.sql
CREATE DATABASE IF NOT EXISTS topic_matching_dev CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS topic_matching_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'topic_matching'@'localhost' IDENTIFIED BY 'topic_matching';
CREATE USER IF NOT EXISTS 'topic_matching'@'127.0.0.1' IDENTIFIED BY 'topic_matching';

GRANT ALL PRIVILEGES ON topic_matching_dev.* TO 'topic_matching'@'localhost', 'topic_matching'@'127.0.0.1';
GRANT ALL PRIVILEGES ON topic_matching_test.* TO 'topic_matching'@'localhost', 'topic_matching'@'127.0.0.1';
