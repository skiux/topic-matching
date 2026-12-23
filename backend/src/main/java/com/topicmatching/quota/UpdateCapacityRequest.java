package com.topicmatching.quota;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

record UpdateCapacityRequest(@NotNull @Min(1) Integer capacity) {
}
