package com.topicmatching.application;

import java.util.List;

import com.topicmatching.batch.Round;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param applicationIds all submitted applications of the round, the first choice first */
record UpdateOrderRequest(@NotNull @Size(max = Round.MAX_PREFERENCE_LIMIT) List<@NotNull Long> applicationIds) {
}
