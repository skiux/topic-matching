package com.topicmatching.topic;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ReviewDecision {

    APPROVE(ReviewStatus.APPROVED),
    RETURN(ReviewStatus.RETURNED);

    private final ReviewStatus status;
}
