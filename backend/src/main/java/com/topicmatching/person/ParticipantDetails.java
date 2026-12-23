package com.topicmatching.person;

import lombok.Getter;
import lombok.Setter;

/** A participant with the student's present data. */
@Getter
@Setter
public class ParticipantDetails {

    private Student student;
    /** The one that counts for the batch. */
    private Major major;
    private Major presentMajor;
    private MatchStatus matchStatus;
}
