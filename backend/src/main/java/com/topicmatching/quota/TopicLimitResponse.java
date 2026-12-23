package com.topicmatching.quota;

/** @param activeCount the applications that count towards the limit */
record TopicLimitResponse(long topicId, int applicationLimit, int activeCount) {
}
