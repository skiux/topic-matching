package com.topicmatching.person;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Student extends Person {

    private Long majorId;
    private String className;
}
