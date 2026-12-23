-- What was left when a dual selection round was settled (BR-12). For audits only: the application decides by the
-- present data and never changes these rows.
CREATE TABLE round_settlement (
    round_id           BIGINT      NOT NULL,
    -- The ids of the unmatched participants
    unmatched_students JSON        NOT NULL,
    -- The topics that can still take students, with the free places of the teacher, the topic and every major
    free_places        JSON        NOT NULL,
    settled_at         DATETIME(3) NOT NULL,
    PRIMARY KEY (round_id),
    CONSTRAINT fk_round_settlement_round FOREIGN KEY (round_id) REFERENCES selection_round (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
