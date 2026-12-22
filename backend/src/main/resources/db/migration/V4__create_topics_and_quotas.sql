-- Topics and the counters that limit admissions and applications (docs/design/database.md).
-- A counter never exceeds its limit: the services check that under a row lock, the CHECK constraints
-- are the last line of defence.

CREATE TABLE teacher_quota (
    batch_id   BIGINT       NOT NULL,
    teacher_id BIGINT       NOT NULL,
    capacity   INT UNSIGNED NOT NULL,
    occupied   INT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (batch_id, teacher_id),
    CONSTRAINT fk_teacher_quota_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT fk_teacher_quota_teacher FOREIGN KEY (teacher_id) REFERENCES teacher (id),
    CONSTRAINT ck_teacher_quota_occupied CHECK (occupied <= capacity)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Only the title is required in a draft; the rest is checked when the topic is submitted
CREATE TABLE topic (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    batch_id       BIGINT        NOT NULL,
    teacher_id     BIGINT        NOT NULL,
    title          VARCHAR(200)  NOT NULL,
    requirements   VARCHAR(2000) NULL,
    topic_type     VARCHAR(50)   NULL,
    topic_source   VARCHAR(50)   NULL,
    content        VARCHAR(5000) NULL,
    capacity       INT UNSIGNED  NOT NULL DEFAULT 1,
    occupied       INT UNSIGNED  NOT NULL DEFAULT 0,
    review_status  VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    review_comment VARCHAR(500)  NULL,
    PRIMARY KEY (id),
    -- The topics of a teacher in a batch, for the sum of their capacities (BR-07)
    KEY idx_topic_batch_teacher (batch_id, teacher_id),
    CONSTRAINT fk_topic_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT fk_topic_teacher FOREIGN KEY (teacher_id) REFERENCES teacher (id),
    CONSTRAINT ck_topic_capacity CHECK (capacity >= 1),
    CONSTRAINT ck_topic_occupied CHECK (occupied <= capacity),
    CONSTRAINT ck_topic_review_status CHECK (review_status IN (
        'DRAFT', 'PENDING_REVIEW', 'APPROVED', 'RETURNED', 'WITHDRAWN'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE topic_eligible_major (
    topic_id BIGINT NOT NULL,
    major_id BIGINT NOT NULL,
    PRIMARY KEY (topic_id, major_id),
    CONSTRAINT fk_topic_eligible_major_topic FOREIGN KEY (topic_id) REFERENCES topic (id),
    CONSTRAINT fk_topic_eligible_major_major FOREIGN KEY (major_id) REFERENCES major (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- The override_* columns are set together or not at all (decision 0007)
CREATE TABLE topic_major_quota (
    topic_id         BIGINT       NOT NULL,
    major_id         BIGINT       NOT NULL,
    calculated_quota INT UNSIGNED NOT NULL,
    override_quota   INT UNSIGNED NULL,
    override_by      BIGINT       NULL,
    override_at      DATETIME(3)  NULL,
    override_reason  VARCHAR(500) NULL,
    effective_quota  INT UNSIGNED AS (COALESCE(override_quota, calculated_quota)) STORED NOT NULL,
    occupied         INT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (topic_id, major_id),
    CONSTRAINT fk_topic_major_quota_topic FOREIGN KEY (topic_id) REFERENCES topic (id),
    CONSTRAINT fk_topic_major_quota_major FOREIGN KEY (major_id) REFERENCES major (id),
    CONSTRAINT ck_topic_major_quota_occupied CHECK (occupied <= effective_quota)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE round_topic_limit (
    round_id          BIGINT       NOT NULL,
    topic_id          BIGINT       NOT NULL,
    -- 0: the topic cannot be chosen in this round
    application_limit INT UNSIGNED NOT NULL,
    active_count      INT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (round_id, topic_id),
    CONSTRAINT fk_round_topic_limit_round FOREIGN KEY (round_id) REFERENCES selection_round (id),
    CONSTRAINT fk_round_topic_limit_topic FOREIGN KEY (topic_id) REFERENCES topic (id),
    CONSTRAINT ck_round_topic_limit_active CHECK (active_count <= application_limit)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
