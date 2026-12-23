package com.topicmatching.person;

public record MajorResponse(long id, String name) {

    public static MajorResponse of(Major major) {
        return new MajorResponse(major.getId(), major.getName());
    }
}
