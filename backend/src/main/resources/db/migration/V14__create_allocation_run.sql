-- Every freeze of an allocation round (docs/design/allocation.md, section 4). A run is planned when the round is
-- frozen and then committed or voided. No run is ever deleted.
CREATE TABLE allocation_run (
    id                BIGINT          NOT NULL AUTO_INCREMENT,
    batch_id          BIGINT          NOT NULL,
    round_id          BIGINT          NOT NULL,
    -- Counts the freezes of the round from 1 on
    run_no            INT UNSIGNED    NOT NULL,
    status            VARCHAR(20)     NOT NULL,
    algorithm_version VARCHAR(30)     NOT NULL,
    -- A copy of selection_batch.random_seed, so that the run can be reproduced on its own
    seed              BIGINT UNSIGNED NOT NULL,
    -- The canonical text. The type JSON would change the order of the keys, and the digests would not fit any more
    snapshot_json     LONGTEXT        NOT NULL,
    input_sha256      CHAR(64)        NOT NULL,
    snapshot_sha256   CHAR(64)        NOT NULL,
    pool_size         INT UNSIGNED    NOT NULL,
    preference_count  INT UNSIGNED    NOT NULL,
    random_count      INT UNSIGNED    NOT NULL,
    unassigned_count  INT UNSIGNED    NOT NULL,
    triggered_by      BIGINT          NOT NULL,
    started_at        DATETIME(3)     NOT NULL,
    finished_at       DATETIME(3)     NOT NULL,
    committed_by      BIGINT          NULL,
    committed_at      DATETIME(3)     NULL,
    -- NULL for the system, which voids a run that does not fit the present data any more
    voided_by         BIGINT          NULL,
    voided_at         DATETIME(3)     NULL,
    void_reason       VARCHAR(500)    NULL,
    -- NULL in the runs that do not count, so that the unique keys allow any number of voided ones
    planned_flag      TINYINT AS (CASE WHEN status = 'PLANNED' THEN 1 END) STORED,
    committed_flag    TINYINT AS (CASE WHEN status = 'COMMITTED' THEN 1 END) STORED,
    PRIMARY KEY (id),
    KEY idx_allocation_run_batch (batch_id),
    CONSTRAINT uk_allocation_run_no UNIQUE (round_id, run_no),
    CONSTRAINT uk_allocation_run_planned UNIQUE (round_id, planned_flag),
    CONSTRAINT uk_allocation_run_committed UNIQUE (round_id, committed_flag),
    CONSTRAINT fk_allocation_run_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT fk_allocation_run_round FOREIGN KEY (round_id) REFERENCES selection_round (id),
    CONSTRAINT ck_allocation_run_status CHECK (status IN ('PLANNED', 'COMMITTED', 'VOIDED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- The result of every student of the pool and how it came about; what does not apply to the match type is NULL
CREATE TABLE allocation_detail (
    run_id                BIGINT       NOT NULL,
    -- The place of the student in the shuffled order, from 1 on
    sequence_no           INT UNSIGNED NOT NULL,
    student_id            BIGINT       NOT NULL,
    major_id              BIGINT       NOT NULL,
    match_type            VARCHAR(30)  NOT NULL,
    topic_id              BIGINT       NULL,
    teacher_id            BIGINT       NULL,
    preference_rank       INT UNSIGNED NULL,
    application_id        BIGINT       NULL,
    candidate_count       INT UNSIGNED NULL,
    drawn_index           INT UNSIGNED NULL,
    -- Such as 1:TOPIC_FULL,2:MAJOR_QUOTA_FULL
    preference_misses     VARCHAR(100) NOT NULL,
    unmatched_reason_code VARCHAR(30)  NULL,
    -- Set when the run is committed
    admission_id          BIGINT       NULL,
    PRIMARY KEY (run_id, sequence_no),
    CONSTRAINT uk_allocation_detail_student UNIQUE (run_id, student_id),
    CONSTRAINT fk_allocation_detail_run FOREIGN KEY (run_id) REFERENCES allocation_run (id),
    CONSTRAINT ck_allocation_detail_match_type CHECK (match_type IN (
        'ALLOCATION_PREFERENCE', 'ALLOCATION_RANDOM', 'UNASSIGNED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
