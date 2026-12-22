package com.topicmatching.application;

/** The transitions between these are listed in docs/design/state-machines.md, section 2. */
public enum ApplicationStatus {

    SUBMITTED,
    WITHDRAWN,
    RETURNED,
    ADMITTED,
    CONFIRMED,
    CANCELLED
}
