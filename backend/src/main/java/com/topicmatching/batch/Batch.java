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
    private Instant createdAt;
}
