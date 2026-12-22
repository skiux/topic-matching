package com.topicmatching.admission;

/** The transitions between these are listed in docs/design/state-machines.md, section 3. */
public enum AdmissionStatus {

    /** The student has not confirmed yet. */
    PENDING,
    EFFECTIVE,
    CANCELLED,
    REVOKED
}
