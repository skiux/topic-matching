package com.topicmatching.allocation;

import org.springdoc.core.annotations.ParameterObject;

import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;

/**
 * @param matchType null for all
 * @param keyword   a part of the student's number or name or of the topic's title; null for all
 */
@ParameterObject
record AllocationDetailQuery(MatchType matchType, String keyword) {
}
