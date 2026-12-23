package com.topicmatching.common.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** For the operations of administrators that need nothing but a reason, which goes to the business log. */
public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
}
