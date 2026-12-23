package com.topicmatching.allocation;

import jakarta.validation.constraints.NotNull;

/** @param runId the plan that the administrator has looked at, so that no other one is committed by mistake */
record CommitRequest(@NotNull Long runId) {
}
