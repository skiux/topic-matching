-- Applications, admissions and the operation log (docs/design/database.md). These tables have no
-- foreign keys: the implicit shared locks on parent rows would have to be part of the lock order.
-- The services check the references.

CREATE TABLE application (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    round_id        BIGINT       NOT NULL,
    student_id      BIGINT       NOT NULL,
    topic_id        BIGINT       NOT NULL,
    preference_rank INT UNSIGNED NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    -- Why the application was returned or cancelled (section 6.3 of the requirements specification)
    reason_code     VARCHAR(30)  NULL,
    -- The teacher's words when returning it; visible to the student
    reason_text     VARCHAR(500) NULL,
    -- The student's words when applying
    apply_reason    VARCHAR(500) NULL,
    submitted_at    DATETIME(3)  NOT NULL,
    updated_at      DATETIME(3)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_application UNIQUE (round_id, student_id, topic_id),
    KEY idx_application_round_topic (round_id, topic_id),
    CONSTRAINT ck_application_status CHECK (status IN (
        'SUBMITTED', 'WITHDRAWN', 'RETURNED', 'ADMITTED', 'CONFIRMED', 'CANCELLED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Keeps the whole history. Only PENDING and EFFECTIVE rows occupy a place; active_flag is NULL in the
-- others, so the unique key allows one active admission per student and any number of ended ones.
CREATE TABLE admission (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    batch_id       BIGINT      NOT NULL,
    student_id     BIGINT      NOT NULL,
    topic_id       BIGINT      NOT NULL,
    -- Teacher and major at the time of admission; the counters are released by these
    teacher_id     BIGINT      NOT NULL,
    major_id       BIGINT      NOT NULL,
    source         VARCHAR(30) NOT NULL,
    status         VARCHAR(20) NOT NULL,
    active_flag    TINYINT AS (CASE WHEN status IN ('PENDING', 'EFFECTIVE') THEN 1 END) STORED,
    -- NULL without an application: random allocation, manual assignment
    application_id BIGINT      NULL,
    round_id       BIGINT      NULL,
    created_at     DATETIME(3) NOT NULL,
    -- When a pending admission was confirmed, declined, cancelled or revoked
    decided_at     DATETIME(3) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_admission_active UNIQUE (batch_id, student_id, active_flag),
    KEY idx_admission_topic (topic_id),
    CONSTRAINT ck_admission_source CHECK (source IN (
        'DUAL_SELECTION', 'ALLOCATION_PREFERENCE', 'ALLOCATION_RANDOM', 'MANUAL', 'PRE_ASSIGNED')),
    CONSTRAINT ck_admission_status CHECK (status IN ('PENDING', 'EFFECTIVE', 'CANCELLED', 'REVOKED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Append only. The states hold codes, ids and numbers, never personal data (decision 0019, item 8).
CREATE TABLE operation_log (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    -- NULL for operations outside a batch, such as those on accounts
    batch_id     BIGINT       NULL,
    round_id     BIGINT       NULL,
    -- NULL stands for SYSTEM
    actor_id     BIGINT       NULL,
    action       VARCHAR(50)  NOT NULL,
    entity_type  VARCHAR(50)  NOT NULL,
    entity_id    BIGINT       NOT NULL,
    student_id   BIGINT       NULL,
    topic_id     BIGINT       NULL,
    before_state JSON         NULL,
    after_state  JSON         NULL,
    reason_code  VARCHAR(30)  NULL,
    reason       VARCHAR(500) NULL,
    created_at   DATETIME(3)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_operation_log_batch (batch_id),
    KEY idx_operation_log_student (student_id),
    KEY idx_operation_log_topic (topic_id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
