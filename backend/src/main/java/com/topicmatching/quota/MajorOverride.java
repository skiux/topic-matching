package com.topicmatching.quota;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/** @param overrideQuota replaces the calculated quota; null returns to the calculated one */
public record MajorOverride(@NotNull Long majorId, @Nullable @Min(0) Integer overrideQuota) {
}
