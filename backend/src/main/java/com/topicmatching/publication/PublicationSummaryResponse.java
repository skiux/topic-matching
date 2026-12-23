package com.topicmatching.publication;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** @param roundNo null for the final results of the batch */
record PublicationSummaryResponse(long id, @Nullable Integer roundNo, int versionNo, Instant publishedAt) {
}
