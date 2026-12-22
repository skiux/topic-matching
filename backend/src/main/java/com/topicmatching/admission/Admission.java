package com.topicmatching.admission;

import java.time.Instant;

import lombok.Getter;
import lombok.Setter;

/** A student's admission to a topic. Pending and effective ones take a place; all others are history. */
@Getter
@Setter
public class Admission {

    private Long id;
    private long batchId;
    private long studentId;
    private long topicId;
    /** The teacher and the major whose places the admission took; they are released by these ids. */
    private long teacherId;
    private long majorId;
    private AdmissionSource source;
    private AdmissionStatus status;
    /** The application behind the admission, if there is one. */
    private Long applicationId;
    private Long roundId;
    private Instant createdAt;
    /** When and by whom it was confirmed, declined or revoked; nobody if the system did it. */
    private Instant decidedAt;
    private Long decidedBy;

    /** Whether the user asks again for what the user has already done (section 9.3 of the requirements). */
    boolean hasBeenDecidedBy(long userId, AdmissionStatus decision) {
        return status == decision && decidedBy != null && decidedBy == userId;
    }
}
