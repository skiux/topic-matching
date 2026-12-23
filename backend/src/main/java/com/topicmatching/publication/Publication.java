package com.topicmatching.publication;

import java.time.Instant;

import lombok.Getter;
import lombok.Setter;

/** Published results. They are never changed; a correction is published as a new version (decision 0015). */
@Getter
@Setter
class Publication {

    private Long id;
    private long batchId;
    /** Null for the final results of the batch. */
    private Long roundId;
    private int versionNo;
    /** The JSON of a {@link PublicationContent}. */
    private String contentSnapshot;
    private Instant publishedAt;
    private long publisherId;
}
