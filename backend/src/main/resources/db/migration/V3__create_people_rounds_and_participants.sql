-- People, the life cycle of a batch, its rounds and participants (docs/design/database.md).

CREATE TABLE major (
    id   BIGINT       NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_major_name UNIQUE (name)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- student_no and teacher_no are also the user names of the accounts (decision 0014)
CREATE TABLE student (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    user_id    BIGINT        NOT NULL,
    student_no VARCHAR(50)   NOT NULL,
    name       VARCHAR(100)  NOT NULL,
    major_id   BIGINT        NOT NULL,
    class_name VARCHAR(100)  NOT NULL,
    -- Introduction and skills, written by the student
    profile    VARCHAR(2000) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_student_user UNIQUE (user_id),
    CONSTRAINT uk_student_no UNIQUE (student_no),
    CONSTRAINT fk_student_user FOREIGN KEY (user_id) REFERENCES sys_user (id),
    CONSTRAINT fk_student_major FOREIGN KEY (major_id) REFERENCES major (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE teacher (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    teacher_no    VARCHAR(50)  NOT NULL,
    name          VARCHAR(100) NOT NULL,
    title         VARCHAR(50)  NULL,
    research_area VARCHAR(500) NULL,
    contact       VARCHAR(200) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_teacher_user UNIQUE (user_id),
    CONSTRAINT uk_teacher_no UNIQUE (teacher_no),
    CONSTRAINT fk_teacher_user FOREIGN KEY (user_id) REFERENCES sys_user (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE selection_batch
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' AFTER name,
    -- 48 random bits, set by the first allocation freeze and never changed afterwards (decision 0010)
    ADD COLUMN random_seed BIGINT UNSIGNED NULL AFTER status,
    ADD CONSTRAINT ck_selection_batch_status CHECK (status IN ('DRAFT', 'IN_PROGRESS', 'CLOSED'));

-- Time windows are half open: start_at <= t < end_at. Advancing early may leave an empty window.
CREATE TABLE batch_stage (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    batch_id   BIGINT      NOT NULL,
    stage_type VARCHAR(20) NOT NULL,
    start_at   DATETIME(3) NOT NULL,
    end_at     DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_batch_stage UNIQUE (batch_id, stage_type),
    CONSTRAINT fk_batch_stage_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT ck_batch_stage_type CHECK (stage_type IN ('TOPIC_REVIEW')),
    CONSTRAINT ck_batch_stage_window CHECK (start_at <= end_at)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE selection_round (
    id                        BIGINT       NOT NULL AUTO_INCREMENT,
    batch_id                  BIGINT       NOT NULL,
    round_no                  INT UNSIGNED NOT NULL,
    round_type                VARCHAR(20)  NOT NULL,
    status                    VARCHAR(20)  NOT NULL DEFAULT 'NOT_STARTED',
    -- NULL until the round has started
    stage                     VARCHAR(20)  NULL,
    -- Applications per student and round; the K of a dual selection round (decision 0008)
    preference_limit          INT UNSIGNED NOT NULL,
    -- Default for round_topic_limit.application_limit; NULL stands for the size of the allocation pool
    default_application_limit INT UNSIGNED NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_selection_round_no UNIQUE (batch_id, round_no),
    CONSTRAINT fk_selection_round_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT ck_selection_round_type CHECK (round_type IN ('DUAL_SELECTION', 'ALLOCATION')),
    CONSTRAINT ck_selection_round_status CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'CLOSED')),
    CONSTRAINT ck_selection_round_stage CHECK (stage IN (
        'FILLING', 'PROCESSING_1', 'PROCESSING_2', 'PROCESSING_3', 'CONFIRMING', 'CLOSED',
        'PREF_FILLING', 'PREF_CLOSED', 'FROZEN', 'COMMITTED', 'SKIPPED')),
    CONSTRAINT ck_selection_round_preference_limit CHECK (preference_limit BETWEEN 1 AND 3)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Only the stages that have a time window
CREATE TABLE round_stage (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    round_id   BIGINT      NOT NULL,
    stage_type VARCHAR(20) NOT NULL,
    start_at   DATETIME(3) NOT NULL,
    end_at     DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_round_stage UNIQUE (round_id, stage_type),
    CONSTRAINT fk_round_stage_round FOREIGN KEY (round_id) REFERENCES selection_round (id),
    CONSTRAINT ck_round_stage_type CHECK (stage_type IN (
        'FILLING', 'PROCESSING_1', 'PROCESSING_2', 'PROCESSING_3', 'CONFIRMING', 'PREF_FILLING')),
    CONSTRAINT ck_round_stage_window CHECK (start_at <= end_at)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- The row of a student guards everything the student has in the batch (docs/design/concurrency.md)
CREATE TABLE batch_student (
    batch_id     BIGINT      NOT NULL,
    student_id   BIGINT      NOT NULL,
    -- The major at the time of joining; quotas, eligibility and allocation use this one (decision 0014)
    major_id     BIGINT      NOT NULL,
    match_status VARCHAR(20) NOT NULL DEFAULT 'UNMATCHED',
    joined_at    DATETIME(3) NOT NULL,
    PRIMARY KEY (batch_id, student_id),
    CONSTRAINT fk_batch_student_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT fk_batch_student_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT fk_batch_student_major FOREIGN KEY (major_id) REFERENCES major (id),
    CONSTRAINT ck_batch_student_match_status CHECK (match_status IN (
        'UNMATCHED', 'MATCHED', 'ALLOCATING', 'MANUAL', 'EXCLUDED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Written when the first round opens; the frozen denominators of the major quotas (BR-08)
CREATE TABLE batch_major_count (
    batch_id          BIGINT       NOT NULL,
    major_id          BIGINT       NOT NULL,
    participant_count INT UNSIGNED NOT NULL,
    frozen_at         DATETIME(3)  NOT NULL,
    PRIMARY KEY (batch_id, major_id),
    CONSTRAINT fk_batch_major_count_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT fk_batch_major_count_major FOREIGN KEY (major_id) REFERENCES major (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
