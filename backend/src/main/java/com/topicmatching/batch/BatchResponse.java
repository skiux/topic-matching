package com.topicmatching.batch;

import java.time.Instant;

record BatchResponse(long id, String name, Instant createdAt) {

    static BatchResponse of(Batch batch) {
        return new BatchResponse(batch.getId(), batch.getName(), batch.getCreatedAt());
    }
}
