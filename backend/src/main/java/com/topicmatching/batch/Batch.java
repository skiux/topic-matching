package com.topicmatching.batch;

import java.time.Instant;

import lombok.Getter;
import lombok.Setter;

/** A selection batch, for example the theses of one graduation year. */
@Getter
@Setter
public class Batch {

    private Long id;
    private String name;
    private BatchStatus status;
    /** The administrator who started the batch; null before that. */
    private Long startedBy;
    /** For the allocation; null until it is frozen for the first time, fixed from then on. */
    private Long randomSeed;
    private Instant createdAt;
}
