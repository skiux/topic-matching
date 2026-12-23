package com.topicmatching.quota;

/** The sums over the teacher quotas and over the approved topics of a batch. */
record QuotaTotals(long teacherCapacity, long teacherOccupied, long topicCapacity, long topicOccupied) {
}
