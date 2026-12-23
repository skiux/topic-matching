package com.topicmatching.application;

import org.jspecify.annotations.Nullable;

import com.topicmatching.common.web.PageResult;

/** @param round null before the first round starts, while no topic is published */
record StudentTopicsResponse(@Nullable CurrentRoundResponse round, PageResult<StudentTopicResponse> topics) {
}
