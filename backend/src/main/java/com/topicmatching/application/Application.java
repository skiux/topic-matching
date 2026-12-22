package com.topicmatching.application;

import java.time.Instant;

import lombok.Getter;
import lombok.Setter;

/** A student's application for a topic in one round. */
@Getter
@Setter
public class Application {

    private Long id;
    private long roundId;
    private long studentId;
    private long topicId;
    private int preferenceRank;
    private ApplicationStatus status;
    private ApplicationReason reasonCode;
    private String reasonText;
    /** Why the student wants the topic. */
    private String applyReason;
    private Instant submittedAt;
    private Instant updatedAt;

    /** Counts towards the limits of the student and the topic (BR-10). */
    boolean isActive() {
        return switch (status) {
            case SUBMITTED, ADMITTED, CONFIRMED -> true;
            case WITHDRAWN, RETURNED, CANCELLED -> false;
        };
    }

    /** The student cannot apply for the topic again in this batch (BR-17). */
    boolean rulesOutReapplying() {
        return reasonCode == ApplicationReason.TEACHER || reasonCode == ApplicationReason.STUDENT_DECLINED;
    }
}
