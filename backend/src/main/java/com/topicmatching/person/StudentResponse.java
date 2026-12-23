package com.topicmatching.person;

record StudentResponse(long id, String studentNo, String name, String className, MajorResponse major) {

    static StudentResponse of(Student student, Major major) {
        return new StudentResponse(student.getId(), student.getNumber(), student.getName(), student.getClassName(),
                MajorResponse.of(major));
    }
}
