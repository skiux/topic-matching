package com.topicmatching.person;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Teacher extends Person {

    /** The professional title. */
    private String title;
    private String researchArea;
}
