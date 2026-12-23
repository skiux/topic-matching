package com.topicmatching.person;

import org.jspecify.annotations.Nullable;

/**
 * @param major        the major that counts for the batch
 * @param presentMajor the present major of the student; null if it is the same
 */
record ParticipantResponse(long studentId, String studentNo, String name, String className, MajorResponse major,
        @Nullable MajorResponse presentMajor, MatchStatus matchStatus) {

    static ParticipantResponse of(ParticipantDetails details) {
        Student student = details.getStudent();
        boolean same = details.getMajor().getId().equals(details.getPresentMajor().getId());
        return new ParticipantResponse(student.getId(), student.getNumber(), student.getName(),
                student.getClassName(), MajorResponse.of(details.getMajor()),
                same ? null : MajorResponse.of(details.getPresentMajor()), details.getMatchStatus());
    }
}
