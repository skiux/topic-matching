package com.topicmatching.allocation;

import org.jspecify.annotations.Nullable;

/**
 * Whether the run gives the same result again.
 *
 * @param problem the first thing that does not fit; null if everything does
 * @param changed how many results administrators have changed since the commit, which is no inconsistency
 */
record AllocationVerificationResponse(@Nullable String problem, int changed) {
}
