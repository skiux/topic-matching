package com.topicmatching.allocation;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** @param confirmationReason why to go on in spite of too few places; null as long as that has not been confirmed */
record FreezeRequest(@Nullable @Size(max = 500)
        @Pattern(regexp = "(?s).*\\S.*", message = "须填写原因") String confirmationReason) {
}
