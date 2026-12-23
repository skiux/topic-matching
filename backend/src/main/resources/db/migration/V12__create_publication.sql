-- Published results (FR-06, decision 0015). Rows are only added: a correction is published as a new version.
CREATE TABLE publication (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    batch_id         BIGINT       NOT NULL,
    -- NULL for the final results of the batch
    round_id         BIGINT       NULL,
    -- Counts within the round, or within the final results of the batch
    version_no       INT UNSIGNED NOT NULL,
    -- What everybody in the batch can read, including names; see PublicationContent
    content_snapshot JSON         NOT NULL,
    published_at     DATETIME(3)  NOT NULL,
    publisher_id     BIGINT       NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_publication_version UNIQUE (batch_id, round_id, version_no),
    CONSTRAINT fk_publication_batch FOREIGN KEY (batch_id) REFERENCES selection_batch (id),
    CONSTRAINT fk_publication_round FOREIGN KEY (round_id) REFERENCES selection_round (id),
    CONSTRAINT fk_publication_publisher FOREIGN KEY (publisher_id) REFERENCES sys_user (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
